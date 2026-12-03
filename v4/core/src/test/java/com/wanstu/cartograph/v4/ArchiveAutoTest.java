package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class ArchiveAutoTest{
    static final String KEY="minecraft:overworld";
    static final OfflineRegionBackfill.Mapper MAPPER=s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s));
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-archive-auto-");
        try{
            Path regions=Files.createDirectory(root.resolve("region"));
            ArchiveBurstTest.fixture(regions.resolve("r.0.0.mca"),48);
            var io=new WorldIoService(root.resolve("geo"),2,32);
            try{
                var p=io.archiveAutoBurst(KEY,regions,-16,16,MAPPER,32).get(20,TimeUnit.SECONDS);
                check(p.committed()==48&&!p.discovered(),"automatic whole-shard publication");
                var timing=io.bootstrapTiming();
                check(timing.shards()==1&&timing.chunks()==48&&timing.readNanos()>0&&timing.mappingNanos()>0
                    &&timing.mergeNanos()>0&&timing.encodeNanos()>0&&timing.commitNanos()>0&&timing.publishNanos()>0,"published stage timing");
                p=LiveShardBootstrapTest.drain(io,regions);
                check(p.committed()==48&&p.unchanged()==48&&p.sourceErrors()==0,"normal cursor verifies automatic build");
            }finally{check(io.close(15,TimeUnit.SECONDS),"auto shutdown");}
            Path focusRegions=Files.createDirectory(root.resolve("focus-region"));
            ArchiveBurstTest.fixture(focusRegions.resolve("r.0.0.mca"),48);
            ArchiveBurstTest.fixture(focusRegions.resolve("r.4.0.mca"),16,128,0);
            io=new WorldIoService(root.resolve("focus"),2,32);
            try{
                var p=io.archiveAutoBurst(KEY,focusRegions,-16,16,MAPPER,16,new RegionShard.Id(2,0)).get(20,TimeUnit.SECONDS);
                check(p.committed()==16,"focused shard first with one lane");
                check(io.read(KEY,Key.of(new GeographicPyramid.Cell(0,128*16,0))).get(5,TimeUnit.SECONDS).data().size()>0,"remote focus visible");
                for(int i=0;i<30&&(!p.discovered()||p.committed()<64);i++)
                    p=io.archiveAutoBurst(KEY,focusRegions,-16,16,MAPPER,16,new RegionShard.Id(2,0)).get(20,TimeUnit.SECONDS);
                check(p.discovered()&&p.committed()==64&&p.sourceErrors()==0,"global cursor still covers all source chunks with persistent focus");
            }finally{check(io.close(15,TimeUnit.SECONDS),"focus shutdown");}
            io=new WorldIoService(root.resolve("pressure"),2,32);
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            OfflineRegionBackfill.Mapper slow=s->{
                if(Thread.currentThread().getName().equals("cartograph-v4-shard-bootstrap")){
                    entered.countDown();
                    try{if(!release.await(5,TimeUnit.SECONDS))throw new IOException("latch");}
                    catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                }
                return MAPPER.map(s);
            };
            try{
                var future=io.archiveAutoBurst(KEY,regions,-16,16,slow,32);
                check(entered.await(5,TimeUnit.SECONDS),"automatic worker entered");
                io.archivePressure(2);release.countDown();
                future.get(20,TimeUnit.SECONDS);
                var p=LiveShardBootstrapTest.drain(io,regions);
                check(p.committed()==48&&p.sourceErrors()==0,"pressure cancellation falls back without data loss");
                check(io.read(KEY,new Key(10,0,0)).get(5,TimeUnit.SECONDS).data().entryAt(0).stats().known()==48*255L,"coverage after fallback");
            }finally{release.countDown();check(io.close(15,TimeUnit.SECONDS),"pressure shutdown");}
            check(Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive()&&t.getName().equals("cartograph-v4-shard-bootstrap")),"worker stopped");
            System.out.println("PASS: automatic cold-shard selection, whole-shard publication, verified fallback, pressure cancellation and worker shutdown");
        }finally{ScaleTest.delete(root);}
    }
}
