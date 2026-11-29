package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;

/** Inspect a stopped QA world's durable pending work without modifying its source or geography. */
public final class ArchivePendingProbe {
    enum Kind { FULL, PROTO, ABSENT, ERROR }
    record Result(Kind kind,String detail){}
    static Result inspect(Path regions,Position pos,int minY,int height){
        int rx=Math.floorDiv(pos.x(),32),rz=Math.floorDiv(pos.z(),32);
        Path file=regions.resolve("r."+rx+"."+rz+".mca");
        if(Files.notExists(file))return new Result(Kind.ABSENT,"region missing");
        try(var reader=new AnvilRegionReader(file,rx,rz)){
            var identity=reader.identity(pos.x(),pos.z());
            if(identity==null)return new Result(Kind.ABSENT,"slot empty");
            try{
                reader.loadFrozenSurface(identity,minY,height);
                return new Result(Kind.FULL,"fully generated");
            }catch(SavedChunkSurface.NotFullyGeneratedException e){
                return new Result(Kind.PROTO,e.getMessage());
            }
        }catch(IOException|RuntimeException e){
            return new Result(Kind.ERROR,ArchiveReconciler.describe(file.getFileName().toString(),e));
        }
    }
    public static void main(String[] args)throws Exception{
        Path source=Path.of(args[0]).toRealPath();
        String dim="minecraft:overworld";
        Path log=source.resolve("cartograph-v4-dev").resolve(HexFormat.of().formatHex(dim.getBytes(java.nio.charset.StandardCharsets.UTF_8))).resolve("dirty.cv4log");
        byte[] initial=Files.readAllBytes(log);
        Path temp=Files.createTempDirectory("cv4-pending-probe-");
        try{
            Files.write(temp.resolve("dirty.cv4log"),initial);
            var dirty=new SavedDirtyIndex(temp);
            var counts=new EnumMap<Kind,Integer>(Kind.class);
            var examples=new EnumMap<Kind,List<String>>(Kind.class);
            int remaining=dirty.size();
            Set<Position> seen=new HashSet<>();
            while(remaining>0){
                var batch=dirty.peek(Math.min(256,remaining));
                if(batch.isEmpty())throw new AssertionError("Pending count mismatch");
                for(var work:batch){
                    if(!seen.add(work.position()))throw new AssertionError("Duplicate pending position");
                    var r=inspect(source.resolve("region"),work.position(),-64,384);
                    counts.merge(r.kind(),1,Integer::sum);
                    var list=examples.computeIfAbsent(r.kind(),k->new ArrayList<>());
                    if(list.size()<5)list.add(work.position()+": "+r.detail());
                    dirty.rotate(work);remaining--;
                }
            }
            if(!Arrays.equals(initial,Files.readAllBytes(log)))throw new AssertionError("Original dirty log changed");
            System.out.println("Pending source classification (stopped save): "+counts+" total="+seen.size());
            for(var entry:examples.entrySet())System.out.println(entry.getKey()+": "+entry.getValue());
            System.out.println("Original dirty log SHA256: "+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(initial)));
            System.out.println("Runtime active/parked distinction cannot be recovered from durable log alone.");
        }finally{ScaleTest.delete(temp);}
    }
}
