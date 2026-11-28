package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Real frozen Anvil input, normal reconciliation (including structures and fingerprints),
 * benchmark-only color mapping. Simulate equal external admission cadence for both APIs. */
public final class ArchiveAdmissionProbe{
    public static void main(String[] args)throws Exception{
        Path input=Path.of(args[0]),output=Path.of(args[1]);
        boolean burst=args[2].equals("burst");
        int delay=Integer.parseInt(args[3]),batch=Integer.parseInt(args[4]);
        Files.createDirectory(output);
        var io=new WorldIoService(output,1,32);
        long start=System.nanoTime(),previous=0,maxDelta=0;
        int admissions=0;
        WorldIoService.ArchiveProgress p=null;
        try{
            do{
                if(admissions>0&&delay>0)Thread.sleep(delay);
                p=(burst?io.archiveBurst("minecraft:overworld",input,-64,384,ArchiveBulkProbe::map,batch):
                    io.archiveStep("minecraft:overworld",input,-64,384,ArchiveBulkProbe::map,batch)).get(30,TimeUnit.SECONDS);
                maxDelta=Math.max(maxDelta,p.committed()-previous);previous=p.committed();admissions++;
                if(p.sourceErrors()!=0)throw new IllegalStateException(p.toString());
                if(admissions>10000)throw new IllegalStateException("Admission cap");
            }while(!p.discovered()||p.pending()>p.waitingActive());
        }finally{if(!io.close(15,TimeUnit.SECONDS))throw new IllegalStateException("Close failed");}
        double seconds=(System.nanoTime()-start)/1e9;
        System.out.printf(Locale.ROOT,"mode=%s batch=%d simulatedAdmissionDelayMs=%d committed=%d decoded=%d deferred=%d errors=%d admissions=%d maxCommitsPerAdmission=%d seconds=%.3f chunks/s=%.1f mapper=benchmark-only%n",
            args[2],batch,delay,p.committed(),p.decoded(),p.deferred(),p.sourceErrors(),admissions,maxDelta,seconds,p.committed()/seconds);
    }
}
