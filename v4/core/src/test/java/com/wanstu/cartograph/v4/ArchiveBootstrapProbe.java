package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Verified read, whole-shard staging, owner publication, indexes and fallback
 * on the same frozen real region fixture as ArchiveAdmissionProbe. */
public final class ArchiveBootstrapProbe{
    public static void main(String[] args)throws Exception{
        Path input=Path.of(args[0]),target=Path.of(args[1]);
        var id=new RegionShard.Id(Integer.parseInt(args[2]),Integer.parseInt(args[3]));
        Files.createDirectory(target);
        var io=new WorldIoService(target,1,32);
        long start=System.nanoTime();
        int n,admissions=0;double bootstrap;
        WorldIoService.ArchiveProgress p;
        try{
            n=io.bootstrapShard("minecraft:overworld",input,-64,384,ArchiveBulkProbe::map,id).get(30,TimeUnit.SECONDS);
            bootstrap=(System.nanoTime()-start)/1e9;
            do{
                if(admissions>0)Thread.sleep(100);
                p=io.archiveBurst("minecraft:overworld",input,-64,384,ArchiveBulkProbe::map,32).get(30,TimeUnit.SECONDS);
                admissions++;
                if(p.sourceErrors()!=0||admissions>1000)throw new IllegalStateException(p.toString());
            }while(!p.discovered()||p.pending()>p.waitingActive());
        }finally{if(!io.close(15,TimeUnit.SECONDS))throw new IllegalStateException("close failed");}
        double total=(System.nanoTime()-start)/1e9;
        if(n!=p.committed()||p.unchanged()!=n)throw new AssertionError("unexpected fallback "+p);
        System.out.printf(Locale.ROOT,"bootstrap=%d bootstrapSeconds=%.3f bootstrapChunks/s=%.1f totalSeconds=%.3f totalChunks/s=%.1f admissions=%d unchanged=%d errors=%d mapper=benchmark-only%n",n,bootstrap,n/bootstrap,total,n/total,admissions,p.unchanged(),p.sourceErrors());
    }
}
