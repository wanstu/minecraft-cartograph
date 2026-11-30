package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Reopen a disposable copy of a completed archive service store, with unchanged
 * frozen source data. Count actual mapper invocations independently of progress. */
public final class RealArchiveRestartProbe {
    public static void main(String[] args)throws Exception{
        if(args.length!=5&&args.length!=6)throw new IllegalArgumentException("regions disposable-store complete-chunks proto-chunks max-redecoded-complete [max-redecoded-proto]");
        Path input=Path.of(args[0]).toRealPath(),output=Path.of(args[1]).toRealPath();
        if(input.startsWith(output)||output.startsWith(input))throw new IllegalArgumentException("disjoint input/store required");
        long complete=Long.parseLong(args[2]),proto=Long.parseLong(args[3]),maxDecoded=Long.parseLong(args[4]);
        long maxProtoDecoded=args.length==6?Long.parseLong(args[5]):proto;
        var mapped=new java.util.concurrent.atomic.AtomicLong();
        var io=new WorldIoService(output,1,32);
        WorldIoService.ArchiveProgress progress=null;
        int rounds=0;
        try{
            do{
                progress=io.archiveBurst("minecraft:overworld",input,-64,384,s->{
                    mapped.incrementAndGet();return ArchiveBulkProbe.map(s);
                },32).get(30,TimeUnit.SECONDS);
                if(progress.sourceErrors()!=0||++rounds>1000)throw new AssertionError(progress);
            }while(!progress.discovered()||progress.pending()>progress.waitingActive());
        }finally{if(!io.close(15,TimeUnit.SECONDS))throw new AssertionError("close failed");}
        System.out.printf("restart rounds=%d decoded=%d mapped=%d unchanged=%d committed=%d pending=%d waitingProto=%d protoDecoded=%d protoReused=%d errors=%d%n",
            rounds,progress.decoded(),mapped.get(),progress.unchanged(),progress.committed(),progress.pending(),progress.waitingProto(),progress.protoDecoded(),progress.protoReused(),progress.sourceErrors());
        if(progress.decoded()>maxDecoded||mapped.get()!=progress.decoded()||progress.committed()!=0||progress.unchanged()!=complete
            ||progress.waitingProto()!=0||progress.protoDecoded()+progress.protoReused()!=proto||progress.protoDecoded()>maxProtoDecoded
            ||progress.sourceErrors()!=0||progress.protectedConflicts()!=0||progress.waitingActive()!=0)
            throw new AssertionError("unchanged restart did unexpected work: "+progress);
        System.out.println("PASS: no geography rewrite; bounded complete re-verification; bounded exact proto re-verification");
    }
}
