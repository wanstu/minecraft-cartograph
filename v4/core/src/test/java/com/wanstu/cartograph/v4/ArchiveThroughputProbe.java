package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Read-only frozen real Anvil benchmark. Counts only fully decoded terrain, not header slots. */
public final class ArchiveThroughputProbe {
    record Stats(long chunks,long proto,long errors,long bytes,long read,long inflate,long surface,long columns,long checksum){
        Stats add(Stats s){return new Stats(chunks+s.chunks,proto+s.proto,errors+s.errors,bytes+s.bytes,read+s.read,inflate+s.inflate,surface+s.surface,columns+s.columns,checksum+s.checksum);}
    }
    static Stats region(Path path,boolean frozen)throws IOException{
        String[] p=path.getFileName().toString().split("\\.");
        int rx=Integer.parseInt(p[1]),rz=Integer.parseInt(p[2]);
        long chunks=0,proto=0,errors=0,bytes=0,read=0,inflate=0,surface=0,columns=0,checksum=0;
        try(var reader=new AnvilRegionReader(path,rx,rz)){
            for(var c:reader.discover()){
                try{
                    long t=System.nanoTime();
                    AnvilRegionReader.Payload payload;
                    if(frozen){payload=reader.loadFrozen(c);read+=System.nanoTime()-t;}
                    else{var encoded=reader.encoded(c);read+=System.nanoTime()-t;t=System.nanoTime();payload=reader.decode(encoded);inflate+=System.nanoTime()-t;}
                    bytes+=payload.nbt().length;
                    t=System.nanoTime();
                    try{
                        var snapshot=SavedChunkSurface.decode(payload.nbt(),c.x(),c.z(),-64,384);
                        for(var col:snapshot.columns())if(col!=null){columns++;checksum+=col.hashCode();}
                        checksum+=snapshot.starts().hashCode();chunks++;
                    }finally{surface+=System.nanoTime()-t;}
                }catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;}
                catch(IOException ex){errors++;if(errors<=1)System.err.println(path.getFileName()+": "+ex);}
            }
        }
        return new Stats(chunks,proto,errors,bytes,read,inflate,surface,columns,checksum);
    }
    public static void main(String[] args)throws Exception{
        Path dir=Path.of(args[0]);int workers=Integer.parseInt(args[1]),limit=Integer.parseInt(args[2]);
        boolean frozen=args.length>3&&args[3].equals("frozen"); List<Path> paths;
        try(var files=Files.list(dir)){paths=files.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().limit(limit).toList();}
        long start=System.nanoTime();
        Stats sum=new Stats(0,0,0,0,0,0,0,0,0);
        try(var pool=Executors.newFixedThreadPool(workers)){
            var futures=new ArrayList<Future<Stats>>();
            for(var path:paths)futures.add(pool.submit(()->region(path,frozen)));
            for(var f:futures)sum=sum.add(f.get());
        }
        double elapsed=(System.nanoTime()-start)/1e9;
        System.out.printf(Locale.ROOT,"frozen="+frozen+" regions=%d workers=%d full=%d proto=%d errors=%d columns=%d checksum=%d seconds=%.3f chunks/s=%.1f nbtMiB=%.1f workerReadMs(frozenIncludesInflate)=%.1f inflateMs=%.1f surfaceMs=%.1f%n",paths.size(),workers,sum.chunks,sum.proto,sum.errors,sum.columns,sum.checksum,elapsed,sum.chunks/elapsed,sum.bytes/1048576.,sum.read/1e6,sum.inflate/1e6,sum.surface/1e6);
        if(sum.chunks==0||sum.errors!=0)throw new IllegalStateException("Incomplete real archive probe");
    }
}