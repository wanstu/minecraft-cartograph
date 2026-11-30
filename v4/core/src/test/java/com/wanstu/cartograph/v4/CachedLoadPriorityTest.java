package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static com.wanstu.cartograph.v4.CapturePump.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Entry;

public final class CachedLoadPriorityTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-load-priority-");
        String key="minecraft:overworld";
        try{
            Entry a=Entry.leaf(new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK),70,70,0,1,2,3);
            Entry[] complete=new Entry[256];Arrays.fill(complete,a);
            Entry[] partial=complete.clone();partial[17]=null;
            var io=new WorldIoService(root,1,16);
            try{
                io.write(key,-2,0,complete).get(10,TimeUnit.SECONDS);
                io.write(key,-1,0,partial).get(10,TimeUnit.SECONDS);
                io.write(key,30,30,complete).get(10,TimeUnit.SECONDS);
            }finally{check(io.close(15,TimeUnit.SECONDS),"initial close");}
            // A previous session recorded unfinished work despite complete map coverage.
            Path dimension=root.resolve(HexFormat.of().formatHex(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            var durable=new SavedDirtyIndex(dimension);
            var dirtyPosition=new ActiveChunkScheduler.Position(30,30);
            var token=durable.mark(List.of(dirtyPosition)).getFirst();
            check(durable.contains(dirtyPosition),"pending token visible");
            durable.park(token);check(durable.contains(dirtyPosition),"parked token visible");
            durable.wake(dirtyPosition);
            check(durable.waitProto(token,0)&&durable.contains(dirtyPosition),"delayed token visible");
            io=new WorldIoService(root,1,16);
            try{
                var dirtyProbe=new ActiveChunkScheduler.LoadProbe(dirtyPosition,1);
                check(io.cachedLoadCoverage(key,List.of(dirtyProbe)).get(10,TimeUnit.SECONDS).isEmpty(),
                    "known durable dirty chunk must not defer even with full coverage");
                var scheduler=new ActiveChunkScheduler(t->null,12000,1,8);
                var cached=scheduler.loadedForProbe(-2,0,false);
                var incomplete=scheduler.loadedForProbe(-1,0,false);
                var missing=scheduler.loadedForProbe(-2,1,false);
                check(scheduler.loadedForProbe(-1,1,true)==null,"new chunk not probed");
                var hit=io.cachedLoadCoverage(key,List.of(cached,incomplete,missing)).get(10,TimeUnit.SECONDS);
                check(hit.equals(List.of(cached)),"exact complete L0 coverage only");
                check(scheduler.deferCachedLoad(cached),"verified coverage changes scheduling");
                check(scheduler.metrics().pendingCacheReviews()==1&&scheduler.metrics().queuedDirty()==3,"review not acknowledged as clean");
                for(int i=0;i<3;i++){
                    Ticket t=scheduler.poll();
                    check(t!=null&&(t.chunkX()!=-2||t.chunkZ()!=0),"missing or new first");
                    scheduler.finish(t,Outcome.COMMITTED);
                }
                check(scheduler.poll()==null,"no immediate cached full resampling");
                scheduler.advance(1200);
                var review=scheduler.poll();
                check(review!=null&&review.chunkX()==-2&&review.chunkZ()==0&&scheduler.columns(review)==null,"bounded full review, no false trusted baseline");
                scheduler.finish(review,Outcome.COMMITTED);
                check(scheduler.metrics().pendingCacheReviews()==0,"receipt clears review");
                var mutation=scheduler.loadedForProbe(10,0,false);
                scheduler.surfaceChanged(10,0,23);
                check(!scheduler.deferCachedLoad(mutation),"mutation wins delayed response");
                var save=scheduler.loadedForProbe(11,0,false);
                scheduler.savedObserved(11,0);
                check(!scheduler.deferCachedLoad(save),"save wins delayed response");
                var stale=scheduler.loadedForProbe(12,0,false);
                scheduler.unloaded(12,0);scheduler.loadedForProbe(12,0,false);
                check(!scheduler.deferCachedLoad(stale),"unload invalidates probe");
                var pending=scheduler.loadedForProbe(13,0,false);
                check(scheduler.deferCachedLoad(pending),"defer before unload");
                scheduler.unloaded(13,0);
                check(scheduler.metrics().pendingCacheReviews()==0&&scheduler.metrics().inactivePending()>0,"unreviewed cache handed off");
                var shutdown=scheduler.loadedForProbe(14,0,false);
                check(scheduler.deferCachedLoad(shutdown),"defer before shutdown");
                scheduler.surfaceChanged(14,0,5);
                check(scheduler.metrics().pendingCacheReviews()==1,"mutation does not prematurely clear review");
                scheduler.prepareShutdown();
                check(scheduler.metrics().pendingCacheReviews()==0&&scheduler.metrics().inactivePending()>=2,"shutdown retains work");
                System.out.println("PASS: cached complete coverage prioritized behind missing/new chunks; bounded full review, mutation/save/stale-response safety and durable handoff");
            }finally{check(io.close(15,TimeUnit.SECONDS),"reopened close");}
        }finally{ScaleTest.delete(root);}
    }
}
