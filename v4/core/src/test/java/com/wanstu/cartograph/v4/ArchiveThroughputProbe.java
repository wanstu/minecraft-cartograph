package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Read-only frozen real Anvil benchmark. Counts only fully decoded terrain, not header slots. */
public final class ArchiveThroughputProbe {
    record Stats(long chunks,long proto,long errors,long bytes,long read,long inflate,long surface,long columns,long checksum,long allocated){
        Stats add(Stats s){return new Stats(chunks+s.chunks,proto+s.proto,errors+s.errors,bytes+s.bytes,read+s.read,inflate+s.inflate,surface+s.surface,columns+s.columns,checksum+s.checksum,allocated+s.allocated);}
    }
    private static final com.sun.management.ThreadMXBean ALLOCATION=allocationBean();
    private static com.sun.management.ThreadMXBean allocationBean(){
        var bean=java.lang.management.ManagementFactory.getThreadMXBean();
        if(bean instanceof com.sun.management.ThreadMXBean b && b.isThreadAllocatedMemorySupported()){
            b.setThreadAllocatedMemoryEnabled(true);return b;
        }
        return null;
    }
    private static long allocated(){return ALLOCATION==null?0:ALLOCATION.getCurrentThreadAllocatedBytes();}
    static Stats region(Path path,boolean frozen,boolean direct,boolean verifiedSurface,boolean verifiedDirect)throws IOException{
        long allocationStart=allocated();
        String[] p=path.getFileName().toString().split("\\.");
        int rx=Integer.parseInt(p[1]),rz=Integer.parseInt(p[2]);
        long chunks=0,proto=0,errors=0,bytes=0,read=0,inflate=0,surface=0,columns=0,checksum=0;
        try(var reader=new AnvilRegionReader(path,rx,rz)){
            for(var c:reader.discover()){
                try{
                    long t=System.nanoTime();
                    if(verifiedDirect){
                        try{
                            var fact=reader.verifiedSurface(c,-64,384);var snapshot=fact.snapshot();
                            for(int i=0;i<256;i++){var col=snapshot.column(i);if(col!=null){columns++;checksum+=col.hashCode();}}
                            checksum+=snapshot.starts().hashCode();chunks++;
                        }finally{surface+=System.nanoTime()-t;}
                        continue;
                    }
                    if(verifiedSurface){
                        var encoded=reader.encoded(c);encoded.fingerprint();read+=System.nanoTime()-t;
                        t=System.nanoTime();
                        try{
                            var snapshot=reader.decodeSurface(encoded,-64,384);
                            for(int i=0;i<256;i++){var col=snapshot.column(i);if(col!=null){columns++;checksum+=col.hashCode();}}
                            checksum+=snapshot.starts().hashCode();chunks++;
                        }finally{surface+=System.nanoTime()-t;}
                        continue;
                    }
                    if(direct){
                        try{
                            var snapshot=reader.loadFrozenSurface(c,-64,384);
                            for(int i=0;i<256;i++){var col=snapshot.column(i);if(col!=null){columns++;checksum+=col.hashCode();}}
                            checksum+=snapshot.starts().hashCode();chunks++;
                        }finally{surface+=System.nanoTime()-t;}
                        continue;
                    }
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
        return new Stats(chunks,proto,errors,bytes,read,inflate,surface,columns,checksum,allocated()-allocationStart);
    }
    public static void main(String[] args)throws Exception{
        Path dir=Path.of(args[0]);int workers=Integer.parseInt(args[1]),limit=Integer.parseInt(args[2]);
        boolean frozen=args.length>3&&args[3].equals("frozen"),direct=args.length>3&&args[3].equals("direct"),verifiedSurface=args.length>3&&args[3].equals("verified-surface"),verifiedDirect=args.length>3&&args[3].equals("verified-direct"); List<Path> paths;
        try(var files=Files.list(dir)){paths=files.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().limit(limit).toList();}
        long start=System.nanoTime();
        Stats sum=new Stats(0,0,0,0,0,0,0,0,0,0);
        try(var pool=Executors.newFixedThreadPool(workers)){
            var futures=new ArrayList<Future<Stats>>();
            for(var path:paths)futures.add(pool.submit(()->region(path,frozen,direct,verifiedSurface,verifiedDirect)));
            for(var f:futures)sum=sum.add(f.get());
        }
        double elapsed=(System.nanoTime()-start)/1e9;
        System.out.printf(Locale.ROOT,"mode="+(verifiedDirect?"verified-direct":verifiedSurface?"verified-surface":direct?"direct":frozen?"frozen":"verified")+" regions=%d workers=%d full=%d proto=%d errors=%d columns=%d checksum=%d seconds=%.3f chunks/s=%.1f nbtMiB=%s workerReadMs(frozenIncludesInflate)=%.1f inflateMs=%.1f %s=%.1f allocatedMiB=%s%n",paths.size(),workers,sum.chunks,sum.proto,sum.errors,sum.columns,sum.checksum,elapsed,sum.chunks/elapsed,direct||verifiedSurface||verifiedDirect?"n/a":String.format(Locale.ROOT,"%.1f",sum.bytes/1048576.),sum.read/1e6,sum.inflate/1e6,direct?"directReadDecodeMs":"surfaceMs",sum.surface/1e6,ALLOCATION==null?"n/a":String.format(Locale.ROOT,"%.1f",sum.allocated/1048576.));
        if(sum.chunks==0||sum.errors!=0)throw new IllegalStateException("Incomplete real archive probe");
    }
}