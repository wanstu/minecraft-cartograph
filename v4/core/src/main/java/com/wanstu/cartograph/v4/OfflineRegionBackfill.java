package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Initial construction from a frozen, read-only save or test copy. Never overwrites live geography. */
public final class OfflineRegionBackfill {
    private OfflineRegionBackfill(){}
    /** May be called concurrently by bounded archive/initial-build workers.
     * Must be thread-safe and must not access live Minecraft chunk state. */
    @FunctionalInterface public interface Mapper {
        FreshRegionBuilder.Columns map(SavedChunkSurface.Snapshot snapshot)throws IOException;
    }
    /** Build one 64x64-chunk shard from its four possible Anvil region files.
     * Source must be frozen (server stopped or independent copy). No live-use arbitration implied.
     */
    public static FreshRegionBuilder.Result buildShard(Path regionDirectory,Path target,RegionShard.Id id,
                                                       int minY,int height,Mapper mapper)throws IOException{
        Objects.requireNonNull(mapper);
        if(Files.exists(id.directory(target)))throw new IOException("Target shard already exists");
        int baseX=Math.multiplyExact(id.x(),2),baseZ=Math.multiplyExact(id.z(),2);
        AnvilRegionReader[] readers=new AnvilRegionReader[4];
        AnvilRegionReader.SavedChunk[][] candidates=new AnvilRegionReader.SavedChunk[4][];
        try{
            for(int dz=0;dz<2;dz++)for(int dx=0;dx<2;dx++){
                int rx=baseX+dx,rz=baseZ+dz,slot=dz*2+dx;
                Path path=regionDirectory.resolve("r."+rx+"."+rz+".mca");
                if(Files.notExists(path))continue;
                if(Files.size(path)==0)continue; // frozen empty placeholder, not a malformed nonempty file
                var reader=new AnvilRegionReader(path,rx,rz);
                readers[slot]=reader;
                candidates[slot]=reader.discoverSlots();
            }
            return FreshRegionBuilder.buildPacked(target,id,(x,z)->{
                if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException("Frozen import cancelled");
                int regionSlot=(Math.floorDiv(z,32)-baseZ)*2+(Math.floorDiv(x,32)-baseX);
                int chunkSlot=Math.floorMod(z,32)*32+Math.floorMod(x,32);
                var regionCandidates=candidates[regionSlot];
                if(regionCandidates==null)return null;
                var c=regionCandidates[chunkSlot];if(c==null)return null;
                SavedChunkSurface.Snapshot snapshot;
                try{snapshot=readers[regionSlot].loadFrozenSurface(c,minY,height);}
                catch(SavedChunkSurface.NotFullyGeneratedException notReady){return null;}
                var mapped=mapper.map(snapshot);
                if(mapped==null)throw new IOException("Mapper rejected observed chunk "+x+","+z);
                return mapped;
            });
        }finally{
            IOException failure=null;
            for(var reader:readers)if(reader!=null)try{reader.close();}catch(IOException e){if(failure==null)failure=e;else failure.addSuppressed(e);}
            if(failure!=null)throw failure;
        }
    }
    /** Frozen inputs only; prepares a private shard for owner-side publication. */
    static FreshRegionBuilder.Staged stageShard(Path regions,Path world,RegionShard.Id id,
            int minY,int height,Mapper mapper)throws IOException{
        return FreshRegionBuilder.stage(world,id,privateRoot->buildShard(regions,privateRoot,id,minY,height,mapper));
    }
    public record BulkResult(int shards,int chunks,long pages,long flushes,long sourceNanos,long mergeNanos,long encodeNanos,long commitNanos){}
    /** Frozen input only. Each worker owns a disjoint shard and its readers,
     * palette buffers and transaction log. The mapper must be thread-safe.
     * A failed run may leave complete published shards, never partial shards;
     * callers must not use a partial output as a completed import. */
    public static BulkResult buildAll(Path regions,Path target,int minY,int height,int workers,Mapper mapper)throws IOException,InterruptedException{
        Objects.requireNonNull(mapper);
        if(workers<1||workers>16)throw new IllegalArgumentException("Workers");
        Path source=regions.toRealPath(),requested=target.toAbsolutePath().normalize();
        if(requested.startsWith(source)||source.startsWith(requested)||requested.getParent()==null)throw new IOException("Source/target overlap");
        // Resolve existing parent aliases before creating anything. A caller must
        // supply a new output directory under an existing, separate parent.
        Path destination=requested.getParent().toRealPath().resolve(requested.getFileName());
        if(destination.startsWith(source)||source.startsWith(destination))throw new IOException("Source/target overlap");
        Set<RegionShard.Id> discovered=new HashSet<>();
        try(var files=Files.newDirectoryStream(source,"r.*.mca")){
            for(Path path:files){
                String[] parts=path.getFileName().toString().split("\\.");
                if(parts.length!=4)continue;
                int x,z;
                try{x=Integer.parseInt(parts[1]);z=Integer.parseInt(parts[2]);Math.multiplyExact(x,32);Math.multiplyExact(z,32);}
                catch(NumberFormatException|ArithmeticException ex){continue;}
                if(!path.getFileName().toString().equals("r."+x+"."+z+".mca")||!Files.isRegularFile(path))continue;
                if(Files.size(path)==0)continue;
                discovered.add(new RegionShard.Id(Math.floorDiv(x,2),Math.floorDiv(z,2)));
            }
        }
        List<RegionShard.Id> ids=discovered.stream().sorted(Comparator.comparingInt(RegionShard.Id::x).thenComparingInt(RegionShard.Id::z)).toList();
        // Exclusive new root prevents mixing a failed import or existing live database.
        Files.createDirectory(destination);
        AtomicInteger next=new AtomicInteger();AtomicReference<Throwable> failed=new AtomicReference<>();
        var totals=new ConcurrentLinkedQueue<FreshRegionBuilder.Result>();
        int count=Math.min(workers,ids.size());
        if(count==0)return new BulkResult(0,0,0,0,0,0,0,0);
        try(var pool=Executors.newFixedThreadPool(count)){
            List<Future<?>> jobs=new ArrayList<>();
            for(int worker=0;worker<count;worker++)jobs.add(pool.submit(()->{
                while(failed.get()==null&&!Thread.currentThread().isInterrupted()){
                    int i=next.getAndIncrement();if(i>=ids.size())break;
                    try{totals.add(buildShard(source,destination,ids.get(i),minY,height,mapper));}
                    catch(IOException|RuntimeException ex){failed.compareAndSet(null,ex);break;}
                }
            }));
            for(var job:jobs)try{job.get();}catch(ExecutionException ex){failed.compareAndSet(null,ex.getCause());}
        }
        if(failed.get()!=null)throw new IOException("Incomplete frozen import; retain only for inspection: "+destination,failed.get());
        int chunks=0;long pages=0,flushes=0,read=0,merge=0,encode=0,commit=0;
        for(var r:totals){chunks=Math.addExact(chunks,r.chunks());pages+=r.pages();flushes+=r.flushes();read+=r.sourceNanos();merge+=r.mergeNanos();encode+=r.encodeNanos();commit+=r.commitNanos();}
        if(totals.size()!=ids.size())throw new IOException("Incomplete frozen import");
        return new BulkResult(totals.size(),chunks,pages,flushes,read,merge,encode,commit);
    }
}
