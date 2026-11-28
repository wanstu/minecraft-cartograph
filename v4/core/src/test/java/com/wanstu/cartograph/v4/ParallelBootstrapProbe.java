package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Benchmark-only mapper, verified Anvil reads, packed LOD, durable structures and fingerprints. */
public final class ParallelBootstrapProbe{
    public static void main(String[] args)throws Exception{
        Path input=Path.of(args[0]),target=Path.of(args[1]);
        int lanes=Integer.parseInt(args[2]);
        if(lanes<1||lanes>2)throw new IllegalArgumentException("lanes");
        var ids=new TreeSet<RegionShard.Id>(Comparator.comparingInt(RegionShard.Id::x).thenComparingInt(RegionShard.Id::z));
        try(var files=Files.list(input)){
            for(var p:files.toList()){
                var m=java.util.regex.Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca").matcher(p.getFileName().toString());
                if(m.matches())ids.add(new RegionShard.Id(Math.floorDiv(Integer.parseInt(m.group(1)),2),Math.floorDiv(Integer.parseInt(m.group(2)),2)));
            }
        }
        Files.createDirectory(target);var list=List.copyOf(ids);
        var io=new WorldIoService(target,1,32);
        long start=System.nanoTime();int count=0;
        double seconds;
        try{
            for(int i=0;i<list.size();i+=lanes)
                count+=io.bootstrapShards("minecraft:overworld",input,-64,384,ArchiveBulkProbe::map,list.subList(i,Math.min(i+lanes,list.size())),false).get(60,TimeUnit.SECONDS);
            seconds=(System.nanoTime()-start)/1e9;
            WorldIoService.ArchiveProgress p=null;
            for(int i=0;i<500;i++){
                p=io.archiveBurst("minecraft:overworld",input,-64,384,ArchiveBulkProbe::map,32).get(30,TimeUnit.SECONDS);
                if(p.discovered()&&p.pending()<=p.waitingActive())break;
            }
            if(p==null||!p.discovered()||p.sourceErrors()!=0||p.committed()!=count||p.unchanged()!=count)throw new AssertionError("verification "+p);
        }finally{if(!io.close(15,TimeUnit.SECONDS))throw new IllegalStateException("close failed");}
        System.out.printf(Locale.ROOT,"lanes=%d shards=%d chunks=%d buildSeconds=%.3f chunks/s=%.1f fullVerifySeconds=%.3f mapper=benchmark-only%n",lanes,list.size(),count,seconds,count/seconds,(System.nanoTime()-start)/1e9);
    }
}
