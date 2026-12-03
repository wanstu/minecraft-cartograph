package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Offline acceptance: compare every FULL source coordinate against durable L0 coverage.
 * Use only frozen source and geography copies; opening geography may repair derivatives. */
public final class ArchiveCoverageProbe {
    public static void main(String[] args)throws IOException{
        if(args.length!=2)throw new IllegalArgumentException("source region directory, geography dimension directory");
        Path regions=Path.of(args[0]),geo=Path.of(args[1]);
        if(!Files.isDirectory(regions)||!Files.isDirectory(geo))throw new IOException("Missing source or geography");
        var world=new WorldGeography(geo,16,128,64L<<20,128L<<20);
        long full=0,covered=0,proto=0,errors=0;
        List<Path> paths;
        try(var files=Files.list(regions)){
            paths=files.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList();
        }
        for(var path:paths){
            var parts=path.getFileName().toString().split("\\.");
            int rx=Integer.parseInt(parts[1]),rz=Integer.parseInt(parts[2]);
            try(var reader=new AnvilRegionReader(path,rx,rz)){
                for(var chunk:reader.discover()){
                    try{
                        reader.loadFrozenSurface(chunk,-64,384);
                    }catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;continue;}
                    catch(IOException ex){errors++;System.err.println("SOURCE "+chunk.x()+","+chunk.z()+": "+ex);continue;}
                    full++;
                    if(world.hasCompleteChunk(chunk.x(),chunk.z()))covered++;
                    else if(full-covered<=20)System.out.println("MISSING "+chunk.x()+","+chunk.z());
                }
            }
        }
        System.out.printf(Locale.ROOT,"regions=%d full=%d covered=%d missing=%d proto=%d errors=%d coverage=%.4f%%%n",paths.size(),full,covered,full-covered,proto,errors,full==0?0:100.0*covered/full);
        if(full==0||full!=covered||errors!=0)throw new IllegalStateException("Coverage gate failed");
    }
}
