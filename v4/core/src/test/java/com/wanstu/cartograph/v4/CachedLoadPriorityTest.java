package com.wanstu.cartograph.v4;

import java.io.RandomAccessFile;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static com.wanstu.cartograph.v4.CapturePump.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class CachedLoadPriorityTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void writeRegionChunk(Path file,int x,int z,byte[] nbt)throws Exception{
        int slot=Math.floorMod(z,32)*32+Math.floorMod(x,32),sector=2;
        int length=nbt.length+1,sectors=(length+4+4095)/4096;
        Files.createDirectories(file.getParent());
        try(var out=new RandomAccessFile(file.toFile(),"rw")){
            out.setLength((long)(sector+sectors)*4096);
            out.seek(slot*4L);out.writeInt((sector<<8)|sectors);
            out.seek(4096L+slot*4L);out.writeInt(123);
            out.seek((long)sector*4096);out.writeInt(length);out.writeByte(3);out.write(nbt);
        }
    }
    static byte[] sourceHash(Path regions,int x,int z)throws Exception{
        Path file=regions.resolve("r."+Math.floorDiv(x,32)+"."+Math.floorDiv(z,32)+".mca");
        try(var reader=new AnvilRegionReader(file,Math.floorDiv(x,32),Math.floorDiv(z,32))){
            var identity=reader.identity(x,z);
            check(identity!=null,"source identity exists");
            var hash=reader.encoded(identity).fingerprint();
            check(reader.isCurrent(),"source stable");
            return hash;
        }
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-load-priority-");
        String key="minecraft:overworld";
        Path dimension=root.resolve(HexFormat.of().formatHex(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        Path regions=Files.createDirectory(root.resolve("region"));
        try{
            byte[] nbt=SavedChunkSurfaceTest.fixture(),changedNbt=nbt.clone();
            changedNbt[changedNbt.length-1]^=1;
            writeRegionChunk(regions.resolve("r.-1.0.mca"),-2,0,nbt);
            Entry a=Entry.leaf(new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK),70,70,0,1,2,3);
            Entry[] complete=new Entry[256];Arrays.fill(complete,a);
            Entry[] partial=complete.clone();partial[17]=null;
            var io=new WorldIoService(root,1,16);
            long revision;
            try{
                io.write(key,-2,0,complete).get(10,TimeUnit.SECONDS);
                io.write(key,-1,0,partial).get(10,TimeUnit.SECONDS);
                io.write(key,30,30,complete).get(10,TimeUnit.SECONDS);
                revision=new WorldGeography(dimension,4,32,8L*1024*1024,8L*1024*1024).chunkPageRevision(-2,0);
            }finally{check(io.close(15,TimeUnit.SECONDS),"initial close");}
            // This is the same durable index populated by successful archive reconciliation.
            var fingerprints=new SourceFingerprints(dimension.resolve("source-structures-v2"));
            fingerprints.record(-2,0,revision,sourceHash(regions,-2,0));fingerprints.flush();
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
                check(io.cachedLoadSources(key,regions,List.of(dirtyProbe)).get(10,TimeUnit.SECONDS).matches().isEmpty(),
                    "known durable dirty chunk cannot defer despite complete coverage");
                var scheduler=new ActiveChunkScheduler(t->null,12000,1,8);
                var cached=scheduler.loadedForProbe(-2,0,false);
                var incomplete=scheduler.loadedForProbe(-1,0,false);
                var missing=scheduler.loadedForProbe(-2,1,false);
                check(scheduler.loadedForProbe(-1,1,true)==null,"new chunk not probed");
                var response=io.cachedLoadSources(key,regions,List.of(cached,incomplete,missing)).get(10,TimeUnit.SECONDS);
                var hit=response.matches();
                check(response.deferred().isEmpty(),"no source-budget deferral for one region");
                check(hit.equals(List.of(cached)),"exact saved source hash and page revision only");
                check(scheduler.deferCachedLoad(cached),"exact source match changes scheduling");
                check(scheduler.metrics().pendingCacheReviews()==1&&scheduler.metrics().queuedDirty()==3,"review not acknowledged as clean");
                for(int i=0;i<3;i++){
                    Ticket t=scheduler.poll();
                    check(t!=null&&(t.chunkX()!=-2||t.chunkZ()!=0),"missing or new first");
                    scheduler.finish(t,Outcome.COMMITTED);
                }
                check(scheduler.poll()==null,"no immediate cached full resampling");
                scheduler.advance(1200);
                var review=scheduler.poll();
                check(review!=null&&review.chunkX()==-2&&review.chunkZ()==0&&scheduler.columns(review)==null,
                    "bounded full review, no false trusted baseline");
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
                check(scheduler.metrics().pendingCacheReviews()==0&&scheduler.metrics().inactivePending()>=1,
                    "unload retains review");
                scheduler.prepareShutdown();
                check(scheduler.metrics().pendingCacheReviews()==0&&scheduler.metrics().inactivePending()>=2,
                    "shutdown retains work");

                // Same header/coordinates but different compressed bytes must force capture.
                writeRegionChunk(regions.resolve("r.-1.0.mca"),-2,0,changedNbt);
                check(io.cachedLoadSources(key,regions,List.of(cached)).get(10,TimeUnit.SECONDS).matches().isEmpty(),
                    "changed saved payload rejects old fingerprint");
                writeRegionChunk(regions.resolve("r.-1.0.mca"),-2,0,nbt);
                check(io.cachedLoadSources(key,regions,List.of(cached)).get(10,TimeUnit.SECONDS).matches().equals(List.of(cached)),
                    "restored exact source matches persisted fingerprint");
                Entry[] changed=complete.clone();
                changed[0]=Entry.leaf(new FeatureDictionary.Feature("minecraft:diamond_block","minecraft:plains",
                    FeatureDictionary.Terrain.ROCK),71,71,0,4,5,6);
                io.write(key,-2,0,changed).get(10,TimeUnit.SECONDS);
                check(io.cachedLoadSources(key,regions,List.of(cached)).get(10,TimeUnit.SECONDS).matches().isEmpty(),
                    "new durable page revision rejects old source fingerprint");
                System.out.println("PASS: persisted exact source identity+page revision, dirty/incomplete/new/missing rejection, source mutation and live revision invalidation, bounded full review and durable handoff");
            }finally{check(io.close(15,TimeUnit.SECONDS),"reopened close");}
        }finally{ScaleTest.delete(root);}
    }
}