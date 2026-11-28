package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class ArchiveLocalityTest{
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-archive-locality-");
        try{
            var id=new RegionShard.Id(-1,-1);
            List<AnvilRegionReader.SavedChunk> order=new ArrayList<>();
            for(int z=-32;z<0;z++)for(int x=-32;x<0;x++)order.add(new AnvilRegionReader.SavedChunk(x,z,2,1,1));
            order.sort(Comparator.comparingInt(SavedArchiveCursor::spatialOrder));
            for(int i=0;i<1024;i+=4){
                var first=order.get(i);
                for(int j=i;j<i+4;j++){
                    var c=order.get(j);
                    check(Math.floorDiv(c.x(),2)==Math.floorDiv(first.x(),2)&&Math.floorDiv(c.z(),2)==Math.floorDiv(first.z(),2),"Morton L0 alignment at negative coordinates");
                }
            }
            var fast=new WorldGeography(root.resolve("fast"),2,16,8*1024*1024,8*1024*1024);
            var reference=new WorldGeography(root.resolve("reference"),2,16,8*1024*1024,8*1024*1024);
            var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
            var chunks=new ArrayList<DiskGeographicPyramid.ChunkSnapshot>();
            var keys=new HashSet<Key>();
            for(int c=0;c<32;c++){
                var pos=order.get(c);Entry[] data=new Entry[256];
                for(int i=0;i<256;i++)if((i+c)%11!=0)data[i]=Entry.leaf(feature,64+(i+c)%23,60+i%17,i%5,17,29,31);
                chunks.add(new DiskGeographicPyramid.ChunkSnapshot(pos.x(),pos.z(),data));
                for(int lod=0;lod<=10;lod++)keys.add(Key.of(new GeographicPyramid.Cell(lod,Math.floorDiv(pos.x()*16,1<<lod),Math.floorDiv(pos.z()*16,1<<lod))));
            }
            var overview=Key.of(new GeographicPyramid.Cell(10,-1,-1));
            check(fast.read(overview).data().size()==0,"missing shard cached");
            fast.publishArchiveBatch(id,chunks);
            reference.ensureShard(id);reference.updateChunks(id,chunks);
            for(var key:keys)check(Arrays.equals(fast.read(key).data().copySlots(),reference.read(key).data().copySlots()),"fresh parity "+key);
            var first=chunks.getFirst();Entry[] live=first.columns();live[0]=Entry.leaf(feature,99,99,0,1,2,3);
            var liveWrite=new DiskGeographicPyramid.ChunkSnapshot(first.x(),first.z(),live);
            fast.updateChunks(id,List.of(liveWrite));reference.updateChunks(id,List.of(liveWrite));
            var extra=order.get(64);var next=new DiskGeographicPyramid.ChunkSnapshot(extra.x(),extra.z(),chunks.getLast().columns());
            fast.publishArchiveBatch(id,List.of(next));reference.updateChunks(id,List.of(next));
            check(fast.matchesChunk(first.x(),first.z(),live),"existing shard live data preserved");
            for(int lod=0;lod<=10;lod++)keys.add(Key.of(new GeographicPyramid.Cell(lod,Math.floorDiv(extra.x()*16,1<<lod),Math.floorDiv(extra.z()*16,1<<lod))));
            var reopened=new WorldGeography(root.resolve("fast"),2,16,8*1024*1024,8*1024*1024);
            for(var key:keys)check(Arrays.equals(reopened.read(key).data().copySlots(),reference.read(key).data().copySlots()),"reopened parity "+key);
            System.out.println("PASS: 1024 negative-coordinate Morton slots, initial packed publication, existing live data, "+keys.size()+" exact L0-L10 page comparisons before/after reopen");
        }finally{ScaleTest.delete(root);}
    }
}
