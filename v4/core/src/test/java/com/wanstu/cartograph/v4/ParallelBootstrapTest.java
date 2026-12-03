package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class ParallelBootstrapTest{
    static final String KEY="minecraft:overworld";
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static void fixture(Path path,int rx,int count)throws IOException{
        try(var out=new RandomAccessFile(path.toFile(),"rw")){
            out.setLength(8192);int sector=2;
            for(int i=0;i<count;i++){
                byte[] nbt=SavedChunkSurfaceTest.fixture("minecraft:full",rx*32+i%32,i/32);
                int sectors=(nbt.length+5+4095)/4096;
                out.setLength((long)(sector+sectors)*4096);
                out.seek(i*4L);out.writeInt((sector<<8)|sectors);
                out.seek(8192L+(sector-2L)*4096);out.writeInt(nbt.length+1);out.writeByte(3);out.write(nbt);
                sector+=sectors;
            }
        }
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("parallel-bootstrap-");
        try{
            Path regions=Files.createDirectory(root.resolve("region"));
            fixture(regions.resolve("r.0.0.mca"),0,48);
            fixture(regions.resolve("r.2.0.mca"),2,48);
            var ids=List.of(new RegionShard.Id(0,0),new RegionShard.Id(1,0));
            var io=new WorldIoService(root.resolve("geo"),2,32);
            var entered=new CountDownLatch(2);var release=new CountDownLatch(1);
            Set<Thread> threads=ConcurrentHashMap.newKeySet();
            OfflineRegionBackfill.Mapper mapper=s->{
                if(threads.add(Thread.currentThread())){
                    entered.countDown();
                    try{if(!release.await(10,TimeUnit.SECONDS))throw new IOException("latch timeout");}
                    catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                }
                return LiveShardBootstrapTest.MAPPER.map(s);
            };
            try{
                var f=io.bootstrapShards(KEY,regions,-16,16,mapper,ids,true);
                check(entered.await(10,TimeUnit.SECONDS),"two disjoint workers entered simultaneously");
                check(io.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data().size()==0,"private staging invisible");
                check(io.bootstrapShard(KEY,regions,-16,16,mapper,new RegionShard.Id(2,0)).get(5,TimeUnit.SECONDS)==0,"global admission cap");
                // Medium pressure retains lane 0, cancels lane 1.
                io.archivePressure(1);release.countDown();
                check(f.get(30,TimeUnit.SECONDS)==48,"one lane survives medium pressure");
                var p=LiveShardBootstrapTest.drain(io,regions);
                check(p.committed()==96&&p.unchanged()==48&&p.sourceErrors()==0,"fallback recovers cancelled lane");
                var page=io.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data();
                check(page.entryAt(0).stats().known()==48*255L&&page.entryAt(1).stats().known()==48*255L,"both shards exact coverage");
            }finally{release.countDown();check(io.close(15,TimeUnit.SECONDS),"close");}
            check(threads.stream().filter(t->t.getName().equals("cartograph-v4-shard-bootstrap")).count()==2&&threads.stream().noneMatch(Thread::isAlive),"actual bootstrap and decode threads joined");
            check(Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive()&&
                (t.getName().equals("cartograph-v4-shard-bootstrap")||t.getName().equals("cartograph-v4-archive-decode"))),"workers terminated");
            var both=new WorldIoService(root.resolve("both"),2,32);
            try{
                check(both.bootstrapShards(KEY,regions,-16,16,LiveShardBootstrapTest.MAPPER,ids,true).get(30,TimeUnit.SECONDS)==96,"both publish at low pressure");
                check(LiveShardBootstrapTest.drain(both,regions).unchanged()==96,"both fingerprints durable");
            }finally{check(both.close(15,TimeUnit.SECONDS),"close both");}
            // Deterministic four-lane admission independent of the test host CPU count.
            Path wideRegions=Files.createDirectory(root.resolve("wide-region"));
            for(int i=0;i<4;i++)fixture(wideRegions.resolve("r."+(2*i)+".0.mca"),2*i,48);
            for(boolean pressure:List.of(false,true)){
                var wide=new WorldIoService(root.resolve("wide-"+pressure),2,32,
                    TimeUnit.MILLISECONDS.toNanos(200),MapRaster::build,4);
                var fourEntered=new CountDownLatch(4);var fourRelease=new CountDownLatch(1);
                Set<Thread> fourThreads=ConcurrentHashMap.newKeySet();
                OfflineRegionBackfill.Mapper fourMapper=s->{
                    if(fourThreads.add(Thread.currentThread())){
                        fourEntered.countDown();
                        try{if(!fourRelease.await(10,TimeUnit.SECONDS))throw new IOException("latch timeout");}
                        catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                    }
                    return LiveShardBootstrapTest.MAPPER.map(s);
                };
                try{
                    var future=wide.archiveAutoBurst(KEY,wideRegions,-16,16,fourMapper,32);
                    check(fourEntered.await(10,TimeUnit.SECONDS),"four automatic disjoint workers entered simultaneously");
                    check(wide.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data().size()==0,"four private stages invisible");
                    check(wide.bootstrapShard(KEY,wideRegions,-16,16,fourMapper,new RegionShard.Id(5,0)).get(5,TimeUnit.SECONDS)==0,"one global admission");
                    if(pressure)wide.archivePressure(1);
                    fourRelease.countDown();
                    var first=future.get(30,TimeUnit.SECONDS);
                    check(first.committed()==(pressure?48:192),"four-lane publication or pressure cancellation");
                    var complete=LiveShardBootstrapTest.drain(wide,wideRegions);
                    check(complete.committed()==192&&complete.sourceErrors()==0,"all four shards eventually covered");
                }finally{fourRelease.countDown();check(wide.close(15,TimeUnit.SECONDS),"wide shutdown");}
                check(fourThreads.stream().noneMatch(Thread::isAlive),"four workers joined");
            }
            System.out.println("PASS: two and four concurrent disjoint shards, private staging, global admission cap, pressure cancellation, fallback, durable fingerprints and shutdown");
        }finally{ScaleTest.delete(root);}
    }
}
