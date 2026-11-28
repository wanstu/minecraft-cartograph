package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class LiveShardBootstrapTest{
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    static final String KEY="minecraft:overworld";
    static final OfflineRegionBackfill.Mapper MAPPER=s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s));
    static WorldIoService.ArchiveProgress drain(WorldIoService io,Path regions)throws Exception{
        WorldIoService.ArchiveProgress p=null;
        for(int i=0;i<100;i++){
            p=io.archiveBurst(KEY,regions,-16,16,MAPPER,32).get(10,TimeUnit.SECONDS);
            if(p.discovered()&&p.pending()<=p.waitingActive())return p;
        }
        throw new AssertionError("Discovery incomplete "+p);
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-live-shard-bootstrap-");
        try{
            Path regions=Files.createDirectory(root.resolve("region"));
            ArchiveBurstTest.fixture(regions.resolve("r.0.0.mca"),48);
            var id=new RegionShard.Id(0,0);
            var io=new WorldIoService(root.resolve("geo"),2,32);
            try{
                io.gate(KEY).loaded(0,0);
                int n=io.bootstrapShard(KEY,regions,-16,16,MAPPER,id).get(20,TimeUnit.SECONDS);
                check(n==47,"skip active source");
                check(io.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data().entryAt(0).stats().known()==47*255L,"only observed cold columns");
                check(io.bootstrapShard(KEY,regions,-16,16,MAPPER,id).get(5,TimeUnit.SECONDS)==0,"existing shard not overwritten");
                io.gate(KEY).unloaded(0,0);
                var p=drain(io,regions);
                check(p.committed()==48&&p.unchanged()==47&&p.sourceErrors()==0,"fallback scan and source fingerprints");
            }finally{check(io.close(15,TimeUnit.SECONDS),"close first service");}
            io=new WorldIoService(root.resolve("collision"),2,32);
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            var slow=(OfflineRegionBackfill.Mapper)s->{
                entered.countDown();
                try{if(!release.await(5,TimeUnit.SECONDS))throw new IOException("latch");}
                catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                return MAPPER.map(s);
            };
            try{
                var f=io.bootstrapShard(KEY,regions,-16,16,slow,id);
                check(entered.await(5,TimeUnit.SECONDS),"worker entered");
                check(io.bootstrapShard(KEY,regions,-16,16,MAPPER,id).get(5,TimeUnit.SECONDS)==0,"one worker admission");
                try{io.archiveStep(KEY,regions,-16,16,MAPPER,32).get(5,TimeUnit.SECONDS);throw new AssertionError("scan during reservation");}
                catch(ExecutionException ex){check(ex.getCause() instanceof RejectedExecutionException,"fallback cursor not advanced");}
                io.gate(KEY).loaded(0,0);io.gate(KEY).unloaded(0,0);
                release.countDown();
                check(f.get(20,TimeUnit.SECONDS)==0,"load/unload invalidates entire stage");
                check(io.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data().size()==0,"rejected stage invisible");
                var p=drain(io,regions);
                check(p.committed()==48&&p.sourceErrors()==0,"all rejected work recovered by normal cursor");
            }finally{release.countDown();check(io.close(15,TimeUnit.SECONDS),"close collision service");}
            io=new WorldIoService(root.resolve("changed-source"),2,32);
            try{
                var source=regions.resolve("r.0.0.mca");
                var modified=Files.getLastModifiedTime(source);
                var changed=new java.util.concurrent.atomic.AtomicBoolean();
                var n=io.bootstrapShard(KEY,regions,-16,16,snap->{
                    if(changed.compareAndSet(false,true))Files.setLastModifiedTime(source,java.nio.file.attribute.FileTime.fromMillis(modified.toMillis()+5000));
                    return MAPPER.map(snap);
                },id).get(20,TimeUnit.SECONDS);
                check(n==0,"changed region rejects private stage");
                check(io.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data().size()==0,"changed source invisible");
                check(drain(io,regions).committed()==48,"changed source fallback");
            }finally{check(io.close(15,TimeUnit.SECONDS),"close changed source service");}
            check(Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive()&&t.getName().equals("cartograph-v4-shard-bootstrap")),"worker terminated");
            System.out.println("PASS: verified live shard 48 chunks, active exclusion, durable fingerprints, bounded worker, invalidated reservation, fallback and shutdown");
        }finally{ScaleTest.delete(root);}
    }
}
