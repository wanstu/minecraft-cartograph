package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class RasterWorkerTest {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-raster-worker-");
        String dim="minecraft:overworld"; Key key=new Key(0,0,0);
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        var calls=new AtomicInteger();
        var io=new WorldIoService(root,1,16,TimeUnit.SECONDS.toNanos(2),p->{
            if(calls.incrementAndGet()==1){
                entered.countDown();
                try{if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("latch timeout");}
                catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
            }
            return MapRaster.build(p);
        });
        try{
            var f=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
            Entry[] columns=new Entry[256];Arrays.fill(columns,Entry.leaf(f,70,70,0,1,2,3));
            io.write(dim,0,0,columns).get(5,TimeUnit.SECONDS);
            long sequence=io.presentationChanges(dim).sequence();
            var first=io.rasterObservation(dim,key);
            check(entered.await(5,TimeUnit.SECONDS),"worker entered");
            check(!first.isDone(),"raster blocked");
            Arrays.fill(columns,Entry.leaf(f,80,80,0,1,2,3));
            io.write(dim,0,0,columns).get(5,TimeUnit.SECONDS);
            check(io.read(dim,key).get(5,TimeUnit.SECONDS).data().entryAt(0).stats().surfaceSum()==80,"durable IO proceeds");
            check(io.presentationChanges(dim).sequence()>sequence,"publication advanced");
            var queued=new ArrayList<CompletableFuture<MapPresentationClient.Observation>>();
            for(int i=0;i<4;i++)queued.add(io.rasterObservation(dim,key));
            io.read(dim,key).get(5,TimeUnit.SECONDS); // IO barrier: all four admitted
            var rejected=io.rasterObservation(dim,key);
            try{rejected.get(5,TimeUnit.SECONDS);throw new AssertionError("expected bounded rejection");}
            catch(ExecutionException ex){check(ex.getCause() instanceof RejectedExecutionException,"queue full");}
            check(queued.get(0).cancel(false),"cancel queued");
            var replacement=io.rasterObservation(dim,key);
            io.read(dim,key).get(5,TimeUnit.SECONDS);
            release.countDown();
            var old=first.get(5,TimeUnit.SECONDS);
            check(old.sequence()==sequence&&old.raster().surface(0)==70,"immutable snapshot and original stamp");
            for(int i=1;i<4;i++)check(queued.get(i).get(5,TimeUnit.SECONDS).raster().surface(0)==80,"new snapshot");
            check(replacement.get(5,TimeUnit.SECONDS).raster().surface(0)==80,"cancel freed queue slot");
            check(calls.get()==5,"cancelled work never computed");
        }finally{
            release.countDown();
            check(io.close(15,TimeUnit.SECONDS),"closed");
            ScaleTest.delete(root);
        }
        check(Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive()&&t.getName().equals("cartograph-v4-raster")),"worker joined");
        System.out.println("PASS: raster worker isolation, immutable stamped reads, bounded backpressure, queued cancellation and shutdown");
    }
}
