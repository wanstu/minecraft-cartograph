package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class ArchiveBurstTest{
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static void fixture(Path region,int count)throws IOException{
        fixture(region,count,0,0);
    }
    static void fixture(Path region,int count,int originX,int originZ)throws IOException{
        try(var out=new RandomAccessFile(region.toFile(),"rw")){
            out.setLength(8192);
            int sector=2;
            for(int i=0;i<count;i++){
                byte[] bytes=SavedChunkSurfaceTest.fixture("minecraft:full",originX+i%32,originZ+i/32);
                int sectors=(bytes.length+5+4095)/4096;
                out.setLength((long)(sector+sectors)*4096);
                out.seek(i*4L);out.writeInt((sector<<8)|sectors);
                out.seek(4096+i*4L);out.writeInt(123);
                out.seek(sector*4096L);out.writeInt(bytes.length+1);out.writeByte(3);out.write(bytes);
                sector+=sectors;
            }
        }
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-archive-burst-");
        try{
            Path regions=Files.createDirectory(root.resolve("region"));
            fixture(regions.resolve("r.0.0.mca"),48);
            String key="minecraft:overworld";
            var io=new WorldIoService(root.resolve("geo"),2,32,TimeUnit.SECONDS.toNanos(10));
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            var mapped=new AtomicInteger();
            OfflineRegionBackfill.Mapper mapper=s->{
                if(mapped.incrementAndGet()==1){
                    entered.countDown();
                    try{if(!release.await(5,TimeUnit.SECONDS))throw new IOException("test latch timeout");}
                    catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
                }
                return FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s));
            };
            try{
                var burst=io.archiveBurst(key,regions,-16,16,mapper,8);
                check(entered.await(5,TimeUnit.SECONDS),"first asynchronous mapping reached");
                check(io.archiveBurst(key,regions,-16,16,mapper,8)==burst,"duplicate burst coalesced");
                var read=io.read(key,Key.of(new GeographicPyramid.Cell(0,0,0)));
                var readAt=new AtomicInteger();
                var readReceipt=read.thenRun(()->readAt.set(mapped.get()));
                readReceipt.get(5,TimeUnit.SECONDS);
                check(readAt.get()<8,"normal read serviced while mapping is blocked");
                release.countDown();
                var progress=burst.get(5,TimeUnit.SECONDS);
                long prior=progress.committed(),largest=prior;
                int calls=1;
                while(!progress.discovered()&&calls<30){
                    progress=io.archiveBurst(key,regions,-16,16,mapper,8).get(5,TimeUnit.SECONDS);
                    largest=Math.max(largest,progress.committed()-prior);prior=progress.committed();calls++;
                }
                check(progress.discovered()&&progress.committed()==48,"full burst-driven discovery and commit");
                check(largest>8,"one admission completes multiple batches");
                check(io.read(key,Key.of(new GeographicPyramid.Cell(0,0,0))).get(5,TimeUnit.SECONDS).data().size()>0,"durable map data");
                System.out.println("PASS: completion-driven archive, 48 chunks, admissions="+calls+", largest admission="+largest+", map read while mapping blocked");
            }finally{release.countDown();check(io.close(15,TimeUnit.SECONDS),"closed burst service");}
            check(Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive()&&t.getName().equals("cartograph-v4-archive-decode")),"no decoder thread leak");
        }finally{ScaleTest.delete(root);}
    }
}
