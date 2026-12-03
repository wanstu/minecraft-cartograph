package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;

/** Verified live-source whole-shard preparation. Workers own private files only.
 * The normal archive cursor remains the fallback for every skipped/rejected chunk. */
final class LiveShardBootstrap implements AutoCloseable{
    record Fact(Position position,byte[] hash,List<StructureIndex.Start> starts){
        Fact{hash=hash.clone();starts=List.copyOf(starts);}
        @Override public byte[] hash(){return hash.clone();}
    }
    private final FreshRegionBuilder.Staged stage;
    private final LiveArchiveGate gate;
    private final List<Position> reservations;
    private final List<Fact> facts;
    private final List<AnvilRegionReader.SourceStamp> stamps;
    private boolean closed;
    private final long readNanos,mappingNanos;
    FreshRegionBuilder.Result timings(){return stage.result();}
    long readNanos(){return readNanos;}
    long mappingNanos(){return mappingNanos;}
    private LiveShardBootstrap(FreshRegionBuilder.Staged stage,LiveArchiveGate gate,List<Position> reservations,List<Fact> facts,List<AnvilRegionReader.SourceStamp> stamps,long readNanos,long mappingNanos){
        this.stage=stage;this.gate=gate;this.reservations=List.copyOf(reservations);this.facts=List.copyOf(facts);this.stamps=List.copyOf(stamps);this.readNanos=readNanos;this.mappingNanos=mappingNanos;
    }
    static LiveShardBootstrap build(Path regions,Path world,RegionShard.Id id,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,LiveArchiveGate gate)throws IOException{
        return build(regions,world,id,minY,height,mapper,gate,()->true);
    }
    static LiveShardBootstrap build(Path regions,Path world,RegionShard.Id id,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,LiveArchiveGate gate,java.util.function.BooleanSupplier allowed)throws IOException{
        Objects.requireNonNull(mapper);Objects.requireNonNull(gate);
        var readers=new HashMap<Long,AnvilRegionReader>();
        var candidates=new HashMap<Long,AnvilRegionReader.SavedChunk>();
        var reservations=new ArrayList<Position>();
        var facts=new ArrayList<Fact>();
        FreshRegionBuilder.Staged stage=null;
        long[] nanos=new long[2];
        try{
            int rx0=Math.multiplyExact(id.x(),2),rz0=Math.multiplyExact(id.z(),2);
            for(int dz=0;dz<2;dz++)for(int dx=0;dx<2;dx++){
                int rx=rx0+dx,rz=rz0+dz;
                Path path=regions.resolve("r."+rx+"."+rz+".mca");
                if(Files.notExists(path))continue;
                var reader=new AnvilRegionReader(path,rx,rz);
                readers.put(key(rx,rz),reader);
                for(var c:reader.discover())candidates.put(key(c.x(),c.z()),c);
            }
            stage=FreshRegionBuilder.stagePacked(world,id,(x,z)->{
                if(Thread.currentThread().isInterrupted()||!allowed.getAsBoolean())throw new InterruptedIOException("Bootstrap cancelled or paused by pressure");
                var candidate=candidates.get(key(x,z));
                if(candidate==null||!gate.beginCold(x,z))return null;
                var position=new Position(x,z);reservations.add(position);
                var reader=readers.get(key(Math.floorDiv(x,32),Math.floorDiv(z,32)));
                AnvilRegionReader.SurfaceFact source;
                SavedChunkSurface.Snapshot snapshot;
                long readStarted=System.nanoTime();
                try{source=reader.verifiedSurface(candidate,minY,height);snapshot=source.snapshot();}
                catch(SavedChunkSurface.NotFullyGeneratedException ex){
                    gate.end(x,z);reservations.removeLast();return null;
                 }finally{nanos[0]+=System.nanoTime()-readStarted;}
                long mapStarted=System.nanoTime();
                var mapped=mapper.map(snapshot);
                nanos[1]+=System.nanoTime()-mapStarted;
                if(mapped==null)throw new IOException("Unmapped saved chunk "+position);
                facts.add(new Fact(position,source.hash(),snapshot.starts()));
                return mapped;
            });
            if(stage.result().chunks()!=facts.size())throw new IOException("Bootstrap facts mismatch");
            // Reader failures precede handoff of the completed stage.
            var stamps=readers.values().stream().map(AnvilRegionReader::stamp).toList();
            for(var reader:readers.values())reader.close();
            readers.clear();
            var result=new LiveShardBootstrap(stage,gate,reservations,facts,stamps,nanos[0],nanos[1]);
            stage=null;reservations.clear();return result;
        }finally{
            try{
                for(var reader:readers.values())try{reader.close();}catch(IOException ignored){}
                if(stage!=null)stage.close();
            }finally{for(var p:reservations)gate.end(p.x(),p.z());}
        }
    }
    List<Fact> facts(){return facts;}
    boolean valid(){
        if(closed||!gate.validCold(reservations))return false;
        try{for(var stamp:stamps)if(!stamp.isCurrent())return false;}
        catch(IOException ex){return false;}
        return true;
    }
    boolean valid(Fact fact){return !closed&&gate.validCold(List.of(fact.position()));}
    /** IO owner only. Empty stages must not prevent future live/fresh publication. */
    boolean publish(WorldGeography world)throws IOException{
        if(closed||facts.isEmpty())return false;
        return world.publishStaged(stage,this::valid);
    }
    @Override public void close()throws IOException{
        if(closed)return;closed=true;
        try{stage.close();}finally{for(var p:reservations)gate.end(p.x(),p.z());}
    }
    private static long key(int x,int z){return ((long)x<<32)|Integer.toUnsignedLong(z);}
}
