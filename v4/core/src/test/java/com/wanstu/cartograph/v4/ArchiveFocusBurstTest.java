package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

public final class ArchiveFocusBurstTest {
    static final String KEY="minecraft:overworld";
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("cv4-focus-burst-");
        try{
            var regions=Files.createDirectory(root.resolve("region"));
            ArchiveBurstTest.fixture(regions.resolve("r.0.0.mca"),128);
            ArchiveBurstTest.fixture(regions.resolve("r.4.0.mca"),128,128,0);
            var io=new WorldIoService(root.resolve("geo"),2,32);
            var current=new AtomicBoolean(true);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            var mapped=new AtomicInteger();
            OfflineRegionBackfill.Mapper mapper=s->{
                mapped.incrementAndGet();entered.countDown();
                try{if(!release.await(10,TimeUnit.SECONDS))throw new IOException("latch timeout");}
                catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                return LiveShardBootstrapTest.MAPPER.map(s);
            };
            try{
                var a=new ArchiveFocus(16,1,0,0,31,3);
                var b=new ArchiveFocus(144,1,128,0,159,3);
                var burst=io.focusArchiveBurst(KEY,regions,-16,16,mapper,a,current::get);
                check(entered.await(5,TimeUnit.SECONDS),"first focus batch entered");
                check(io.read(KEY,new Key(0,0,0)).get(5,TimeUnit.SECONDS).data().size()==0,"owner responsive while decoding");
                current.set(false);release.countDown();
                check(!burst.get(10,TimeUnit.SECONDS),"superseded burst ends");
                check(mapped.get()==32,"superseded burst admits no extra batch");
                var second=io.focusArchiveBurst(KEY,regions,-16,16,mapper,b,()->true);
                second.get(10,TimeUnit.SECONDS);
                check(mapped.get()>32,"new target admitted");
                for(int i=0;i<20;i++){
                    if(io.focusArchiveBurst(KEY,regions,-16,16,mapper,b,()->true).get(10,TimeUnit.SECONDS))break;
                }
                for(int x:new int[]{128,159})check(io.read(KEY,new Key(0,x/2,0)).get(5,TimeUnit.SECONDS).data().size()>0,"new target edge");
                check(LiveShardBootstrapTest.drain(io,regions).committed()==256,"authoritative global coverage without duplicate commits");
            }finally{release.countDown();check(io.close(15,TimeUnit.SECONDS),"close");}
            System.out.println("PASS: bounded focus burst, owner responsiveness, stale-view cancellation, complete new view, global coverage");
        }finally{ScaleTest.delete(root);}
    }
}
