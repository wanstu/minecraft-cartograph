package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

public final class ArchiveFocusTest {
    private static final String KEY="minecraft:overworld";
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static boolean visible(WorldIoService io,int x,int z)throws Exception{
        return !io.read(KEY,new Key(0,Math.floorDiv(x,2),Math.floorDiv(z,2)))
            .get(5,TimeUnit.SECONDS).data().entries().isEmpty();
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("cv4-focus-");
        try{
            var regions=Files.createDirectory(root.resolve("region"));
            ArchiveBurstTest.fixture(regions.resolve("r.0.0.mca"),48);
            ArchiveBurstTest.fixture(regions.resolve("r.4.0.mca"),48,128,0);
            for(boolean overlap:new boolean[]{false,true}){
                var io=new WorldIoService(root.resolve("geo-"+overlap),2,32);
                var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
                var slow=(OfflineRegionBackfill.Mapper)s->{
                    if(s.x()==0&&s.z()==0&&Thread.currentThread().getName().contains("bootstrap")){
                        entered.countDown();
                        try{if(!release.await(15,TimeUnit.SECONDS))throw new IOException("latch timeout");}
                        catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
                    }
                    return LiveShardBootstrapTest.MAPPER.map(s);
                };
                try{
                    var boot=io.bootstrapShard(KEY,regions,-16,16,slow,new RegionShard.Id(0,0));
                    check(entered.await(5,TimeUnit.SECONDS),"global cold build is blocked");
                    int x=overlap?8:136;
                    check(!visible(io,x,0),"no pre-existing target");
                    io.focusArchiveStep(KEY,regions,-16,16,slow,x,0).get(8,TimeUnit.SECONDS);
                    check(!boot.isDone()&&visible(io,x,0),"small focus batch visible before global cold build completes");
                    int other=overlap?25:153;
                    check(!visible(io,other,0),"second target initially absent in same partially built shard");
                    io.focusArchiveStep(KEY,regions,-16,16,slow,other,0).get(8,TimeUnit.SECONDS);
                    check(visible(io,other,0),"new focus updates already-published partial shard");
                    release.countDown();
                    check(boot.get(20,TimeUnit.SECONDS)==(overlap?0:48),"cold stage cannot overwrite published focus batch");
                    var p=LiveShardBootstrapTest.drain(io,regions);
                    check(p.discovered()&&p.committed()==96&&p.sourceErrors()==0,"global discovery fills every original chunk without duplicate commits");
                    check(visible(io,0,0)&&visible(io,159,0),"distant leaves are retained");
                }finally{release.countDown();check(io.close(15,TimeUnit.SECONDS),"clean shutdown");}
            }
            System.out.println("PASS: center-first small batches while cold build runs; partial shard and focus replacement; collision-safe publication; full global coverage");
        }finally{ScaleTest.delete(root);}
    }
}
