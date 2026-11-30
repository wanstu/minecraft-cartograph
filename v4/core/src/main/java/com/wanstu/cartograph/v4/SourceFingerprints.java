package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;

/** A derived, bounded region-local index of compressed source fingerprints.
 * A hit also requires the actual durable leaf-page revision to match.
 * Commit geography first; an interrupted index write can only cause extra verification.
 */
final class SourceFingerprints {
    private static final int MAGIC=0x43563453,VERSION=1,N=1024,STRIDE=40,SIZE=16+N*STRIDE+4;
    record Fact(int x,int z,long revision,byte[] hash){
        Fact{hash=hash.clone();}
        @Override public byte[] hash(){return hash.clone();}
    }
    record Region(int x,int z){
        static Region of(int x,int z){return new Region(Math.floorDiv(x,32),Math.floorDiv(z,32));}
        Path file(Path root){return root.resolve("r."+x+"."+z+".cv4src");}
    }
    private static final class Page{
        final long[] revisions=new long[N];
        final byte[][] hashes=new byte[N][];
        boolean dirty;
    }
    private final Path root;
    private final LinkedHashMap<Region,Page> cache=new LinkedHashMap<>(16,.75f,true);
    private long flushes;
    SourceFingerprints(Path root)throws IOException{this.root=root;Files.createDirectories(root);}
    private static int slot(int x,int z){return Math.floorMod(z,32)*32+Math.floorMod(x,32);}
    private Page page(Region key)throws IOException{
        Page p=cache.get(key);if(p!=null)return p;
        if(cache.size()>=8){
            var it=cache.entrySet().iterator();var oldest=it.next();
            flush(oldest.getKey(),oldest.getValue());it.remove();
        }
        p=new Page();Path path=key.file(root);
        if(Files.isRegularFile(path)&&Files.size(path)==SIZE){
            byte[] data=Files.readAllBytes(path);ByteBuffer b=ByteBuffer.wrap(data);
            if(data.length==SIZE&&b.getInt()==MAGIC&&b.getInt()==VERSION&&b.getInt()==key.x&&b.getInt()==key.z
                &&b.getInt(SIZE-4)==crc(data,SIZE-4)){
                for(int i=0;i<N;i++){
                    long revision=b.getLong();byte[] hash=new byte[32];b.get(hash);
                    if(revision>0){p.revisions[i]=revision;p.hashes[i]=hash;}
                }
            }
        }
        cache.put(key,p);return p;
    }
    boolean matches(int x,int z,long revision,byte[] hash)throws IOException{
        if(revision<=0)return false;
        Page p=page(Region.of(x,z));int i=slot(x,z);
        return p.revisions[i]==revision&&Arrays.equals(p.hashes[i],hash);
    }
    void record(int x,int z,long revision,byte[] hash)throws IOException{
        recordBatch(List.of(new Fact(x,z,revision,hash)));
    }
    /** Update each decoded region page once per reconciliation batch. */
    void recordBatch(Collection<Fact> facts)throws IOException{
        Map<Region,List<Fact>> groups=new LinkedHashMap<>();
        for(var fact:facts)if(fact.revision()>0&&fact.hash().length==32)
            groups.computeIfAbsent(Region.of(fact.x(),fact.z()),k->new ArrayList<>()).add(fact);
        for(var group:groups.entrySet()){
            Page p=page(group.getKey());
            for(var fact:group.getValue()){
                int i=slot(fact.x(),fact.z());byte[] hash=fact.hash();
                if(p.revisions[i]==fact.revision()&&Arrays.equals(p.hashes[i],hash))continue;
                p.revisions[i]=fact.revision();p.hashes[i]=hash;p.dirty=true;
            }
        }
    }
    /** Advance only previously verified, untouched siblings after an owner-thread
     * archive commit. A crash before this index update merely causes a recheck.
     * Never promote stale fingerprints or chunks included in the write batch. */
    void advanceUnchangedPage(int x,int z,long before,long after,int writtenMask)throws IOException{
        if((x&1)!=0||(z&1)!=0||writtenMask<=0||(writtenMask&~15)!=0)
            throw new IllegalArgumentException("L0 page change");
        if(before<=0||after<=0||before==after)return;
        Page p=page(Region.of(x,z));
        for(int i=0;i<4;i++){
            if((writtenMask&(1<<i))!=0)continue;
            int slot=slot(x+(i&1),z+(i>>>1));
            if(p.revisions[slot]==before&&p.hashes[slot]!=null){
                p.revisions[slot]=after;p.dirty=true;
            }
        }
    }
    /** Structure-only live changes do not advance terrain revisions. Invalidate
     * their matching source record durably before publishing the new metadata. */
    void invalidateBeforeMetadataChange(int x,int z,long revision)throws IOException{
        if(revision<=0)return;
        Region key=Region.of(x,z);Page p=page(key);int i=slot(x,z);
        if(p.revisions[i]!=revision||p.hashes[i]==null)return;
        p.revisions[i]=0;p.hashes[i]=null;p.dirty=true;
        flush(key,p);
    }
    long flushCount(){return flushes;}
    void flush()throws IOException{for(var e:cache.entrySet())flush(e.getKey(),e.getValue());}
    private void flush(Region key,Page p)throws IOException{
        if(!p.dirty)return;
        byte[] data=new byte[SIZE];ByteBuffer b=ByteBuffer.wrap(data);
        b.putInt(MAGIC).putInt(VERSION).putInt(key.x).putInt(key.z);
        byte[] zero=new byte[32];
        for(int i=0;i<N;i++)b.putLong(p.revisions[i]).put(p.hashes[i]==null?zero:p.hashes[i]);
        b.putInt(crc(data,SIZE-4));
        Path tmp=Files.createTempFile(root,".source-",".tmp");
        try{
            try(var out=new RandomAccessFile(tmp.toFile(),"rw")){out.write(data);out.getChannel().force(true);}
            Files.move(tmp,key.file(root),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            p.dirty=false;flushes++;
        }finally{Files.deleteIfExists(tmp);}
    }
    private static int crc(byte[] data,int length){CRC32C c=new CRC32C();c.update(data,0,length);return (int)c.getValue();}
}
