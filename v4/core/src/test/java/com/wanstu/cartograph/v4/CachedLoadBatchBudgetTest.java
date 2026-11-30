package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class CachedLoadBatchBudgetTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-cache-budget-");
        String dimension="minecraft:overworld";
        Path dim=root.resolve(HexFormat.of().formatHex(dimension.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        Path regions=Files.createDirectory(root.resolve("region"));
        var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        Entry[] columns=new Entry[256];Arrays.fill(columns,Entry.leaf(feature,70,70,0,1,2,3));
        byte[] nbt=SavedChunkSurfaceTest.fixture();
        int[] xs={0,32,64,96,128,160,192,224,256};
        var io=new WorldIoService(root,1,32);
        try{
            for(int x:xs){
                CachedLoadPriorityTest.writeRegionChunk(regions.resolve("r."+Math.floorDiv(x,32)+".0.mca"),x,0,nbt);
                io.write(dimension,x,0,columns).get(10,TimeUnit.SECONDS);
            }
        }finally{check(io.close(15,TimeUnit.SECONDS),"initial close");}
        var geo=new WorldGeography(dim,4,32,8L*1024*1024,8L*1024*1024);
        var facts=new ArrayList<SourceFingerprints.Fact>();
        for(int x:xs)facts.add(new SourceFingerprints.Fact(x,0,geo.chunkPageRevision(x,0),
            CachedLoadPriorityTest.sourceHash(regions,x,0)));
        var index=new SourceFingerprints(dim.resolve("source-structures-v2"));
        index.recordBatch(facts);index.flush();
        io=new WorldIoService(root,1,32);
        try{
            var scheduler=new ActiveChunkScheduler(t->null,12000,20,8);
            var probes=new ArrayList<ActiveChunkScheduler.LoadProbe>();
            for(int x:xs)probes.add(scheduler.loadedForProbe(x,0,false));
            var first=io.cachedLoadSources(dimension,regions,probes).get(10,TimeUnit.SECONDS);
            check(first.matches().size()==8&&first.deferred().equals(List.of(probes.get(8))),
                "eight-region admission budget returns the unexamined ninth probe");
            var second=io.cachedLoadSources(dimension,regions,first.deferred()).get(10,TimeUnit.SECONDS);
            check(second.matches().equals(List.of(probes.get(8)))&&second.deferred().isEmpty(),
                "deferred probe is retried and matched on the next batch");
            for(var probe:first.matches())check(scheduler.deferCachedLoad(probe),"matched probe deferred");
            check(scheduler.metrics().pendingCacheReviews()==8,"matched probes receive bounded full review");
            System.out.println("PASS: eight-region cap, no probe loss, deferred source re-admission and full-review preservation");
        }finally{check(io.close(15,TimeUnit.SECONDS),"reopened close");ScaleTest.delete(root);}
    }
}