package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

/** Bounded page-local working arrays; no per-pixel spatial keys or hash lookups. */
public final class DiskGeographicPyramid {
    private final RegionPageStore store;
    private final int maxLod;
    private static final int SLOTS=EDGE*EDGE;
    // Bounded per-shard cache of immutable child-stat identities. Identity
    // matches prove exact inputs, even when child features differ. Null is
    // explicit absence. No mutable page or coordinate is retained.
    static final class ParentFacts{
        private static final int SIZE=256;
        private record Fact(Aggregate a,Aggregate b,Aggregate c,Aggregate d,Entry result){}
        private final Fact[] slots=new Fact[SIZE];
        private final ArrayList<Aggregate> children=new ArrayList<>(4);
        private static Aggregate stats(Entry e){return e==null?null:e.stats();}
        Entry merge(Entry e0,Entry e1,Entry e2,Entry e3){
            Aggregate a=stats(e0),b=stats(e1),c=stats(e2),d=stats(e3);
            if(a==null&&b==null&&c==null&&d==null)return null;
            int hash=System.identityHashCode(a);
            hash=31*hash+System.identityHashCode(b);
            hash=31*hash+System.identityHashCode(c);
            hash=31*hash+System.identityHashCode(d);
            int i=(hash^(hash>>>16))&(SIZE-1);
            Fact f=slots[i];
            if(f!=null&&f.a==a&&f.b==b&&f.c==c&&f.d==d)return f.result;
            children.clear();
            if(a!=null)children.add(a);
            if(b!=null)children.add(b);
            if(c!=null)children.add(c);
            if(d!=null)children.add(d);
            Entry result=new Entry(Aggregate.merge(children),null);
            slots[i]=new Fact(a,b,c,d,result);
            return result;
        }
    }
    private final ParentFacts parentFacts=new ParentFacts();
    public DiskGeographicPyramid(RegionPageStore store,int maxLod){
        if(maxLod<0||maxLod>10)throw new IllegalArgumentException("LOD");
        this.store=Objects.requireNonNull(store);this.maxLod=maxLod;
    }
    public synchronized Entry get(GeographicPyramid.Cell cell)throws IOException{
        if(cell.level()<0||cell.level()>maxLod)throw new IllegalArgumentException("LOD");
        return store.read(Key.of(cell)).entryAt(Key.slot(cell));
    }
    private static final class WorkPage {
        final Page old;
        Entry[] data;
        final BitSet changed=new BitSet(SLOTS);
        WorkPage(Page old){this.old=old;}
        void put(int slot,Entry entry){
            boolean equal=Objects.equals(old.entryAt(slot),entry);
            // Unchanged recapture must not clone the 1024-slot geographic page.
            // Once changed, retain the working array to support repeated edits
            // to the same cell within a batch, including restoring its old value.
            if(data==null){
                if(equal)return;
                data=old.copySlots();
            }
            data[slot]=entry;
            if(equal)changed.clear(slot);else changed.set(slot);
        }
        Page publish(){
            return Page.fromSlots(old.key(),Math.addExact(old.revision(),1),data);
        }
    }
    private WorkPage page(Map<Key,WorkPage> pages,Key key)throws IOException{
        WorkPage p=pages.get(key);
        if(p==null){p=new WorkPage(store.read(key));pages.put(key,p);}
        return p;
    }
    private static void validateLeaf(Entry e){
        if(e!=null&&e.feature()==null)throw new IllegalArgumentException("Leaf feature");
    }
    public synchronized int update(int x,int z,Entry leaf)throws IOException{
        validateLeaf(leaf);
        Map<Key,WorkPage> pages=new HashMap<>();
        var cell=new GeographicPyramid.Cell(0,x,z);
        page(pages,Key.of(cell)).put(Key.slot(cell),leaf);
        return apply(pages);
    }
    public static final int MAX_BATCH_CHUNKS=256;
    public record ChunkSnapshot(int x,int z,Entry[] columns){
        public ChunkSnapshot{
            Objects.requireNonNull(columns);
            if(columns.length!=256)throw new IllegalArgumentException("Expected 256 columns");
            Math.multiplyExact(x,16);Math.multiplyExact(z,16);
            columns=columns.clone();
        }
        @Override public Entry[] columns(){return columns.clone();}
    }
    public synchronized int updateChunk(int chunkX,int chunkZ,Entry[] columns)throws IOException{
        return updateChunks(List.of(new ChunkSnapshot(chunkX,chunkZ,columns)));
    }
    public synchronized int updateChunks(List<ChunkSnapshot> chunks)throws IOException{return updateChunks(chunks,keys->{});}
    @FunctionalInterface interface BeforeCommit {void invalidate(List<Key> keys)throws IOException;}
    synchronized int updateChunks(List<ChunkSnapshot> chunks,BeforeCommit beforeCommit)throws IOException{
        if(chunks.size()>MAX_BATCH_CHUNKS)throw new IllegalArgumentException("Chunk batch limit");
        Map<Key,WorkPage> pages=new HashMap<>();
        for(var snapshot:chunks){
            int x=Math.multiplyExact(snapshot.x,16),z=Math.multiplyExact(snapshot.z,16);
            WorkPage p=page(pages,new Key(0,Math.floorDiv(x,EDGE),Math.floorDiv(z,EDGE)));
            int startX=Math.floorMod(x,EDGE),startZ=Math.floorMod(z,EDGE);
            for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){
                Entry e=snapshot.columns[dz*16+dx];validateLeaf(e);
                p.put((startZ+dz)*EDGE+startX+dx,e);
            }
        }
        return apply(pages,beforeCommit);
    }
    public record ChunkPatch(int x,int z,Entry[] columns,BitSet mask){
        public ChunkPatch{
            Objects.requireNonNull(columns);Objects.requireNonNull(mask);
            if(columns.length!=256||mask.isEmpty()||mask.length()>256)throw new IllegalArgumentException("Chunk patch");
            Math.multiplyExact(x,16);Math.multiplyExact(z,16);
            columns=columns.clone();mask=(BitSet)mask.clone();
        }
    }
    /** Apply only the selected leaf columns; never reconstruct the other 256 slots.
     * Selected null represents an observed deletion. */
    synchronized int patchChunk(int chunkX,int chunkZ,Entry[] columns,BitSet mask,BeforeCommit beforeCommit)throws IOException{
        return applyMixed(List.of(),List.of(new ChunkPatch(chunkX,chunkZ,columns,mask)),beforeCommit);
    }
    /** Combine full snapshots and column patches in one shard transaction and one durable flush. */
    synchronized int applyMixed(List<ChunkSnapshot> full,List<ChunkPatch> patches,BeforeCommit beforeCommit)throws IOException{
        if(full.size()+patches.size()>MAX_BATCH_CHUNKS)throw new IllegalArgumentException("Chunk batch limit");
        if(full.isEmpty()&&patches.isEmpty())return 0;
        Map<Key,WorkPage> pages=new HashMap<>();
        for(var snapshot:full){
            int x=Math.multiplyExact(snapshot.x,16),z=Math.multiplyExact(snapshot.z,16);
            WorkPage p=page(pages,new Key(0,Math.floorDiv(x,EDGE),Math.floorDiv(z,EDGE)));
            int startX=Math.floorMod(x,EDGE),startZ=Math.floorMod(z,EDGE);
            for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){
                Entry e=snapshot.columns[dz*16+dx];validateLeaf(e);
                p.put((startZ+dz)*EDGE+startX+dx,e);
            }
        }
        for(var patch:patches){
            int x=Math.multiplyExact(patch.x,16),z=Math.multiplyExact(patch.z,16);
            WorkPage p=page(pages,new Key(0,Math.floorDiv(x,EDGE),Math.floorDiv(z,EDGE)));
            int startX=Math.floorMod(x,EDGE),startZ=Math.floorMod(z,EDGE);
            for(int i=patch.mask.nextSetBit(0);i>=0;i=patch.mask.nextSetBit(i+1)){
                Entry e=patch.columns[i];validateLeaf(e);
                p.put((startZ+(i>>>4))*EDGE+startX+(i&15),e);
            }
        }
        return apply(pages,beforeCommit);
    }
    private int apply(Map<Key,WorkPage> pages)throws IOException{return apply(pages,keys->{});}
    private int apply(Map<Key,WorkPage> pages,BeforeCommit beforeCommit)throws IOException{
        if(pages.values().stream().noneMatch(p->!p.changed.isEmpty()))return 0;
        List<Page> writes=new ArrayList<>();
        BitSet parents=new BitSet(SLOTS/4);
        for(int level=0;level<=maxLod&&!pages.isEmpty();level++){
            Map<Key,WorkPage> next=new HashMap<>();
            for(WorkPage p:pages.values()){
                if(p.changed.isEmpty())continue;
                writes.add(p.publish());
                if(level==maxLod)continue;
                // Every aligned 2x2 child group is wholly inside a single 32x32 page.
                Key key=p.old.key();
                WorkPage parent=page(next,new Key(level+1,Math.floorDiv(key.x(),2),Math.floorDiv(key.z(),2)));
                int half=EDGE/2,offsetX=Math.floorMod(key.x(),2)*half,offsetZ=Math.floorMod(key.z(),2)*half;
                parents.clear();
                for(int i=p.changed.nextSetBit(0);i>=0;i=p.changed.nextSetBit(i+1))
                    parents.set((i/EDGE/2)*half+(i%EDGE/2));
                for(int i=parents.nextSetBit(0);i>=0;i=parents.nextSetBit(i+1)){
                    int x=i%half,z=i/half,slot=(z*2)*EDGE+x*2;
                    Entry aggregate=parentFacts.merge(p.data[slot],p.data[slot+1],p.data[slot+EDGE],p.data[slot+EDGE+1]);
                    parent.put((offsetZ+z)*EDGE+offsetX+x,aggregate);
                }
            }
            pages=next;
        }
        if(!writes.isEmpty())beforeCommit.invalidate(writes.stream().map(Page::key).toList());
        store.writeBatch(writes);
        return writes.size();
    }
}
