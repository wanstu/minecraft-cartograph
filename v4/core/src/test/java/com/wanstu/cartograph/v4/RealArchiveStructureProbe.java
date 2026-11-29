package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;

/** Exact persisted start facts and spatial lookup on a frozen real source. */
public final class RealArchiveStructureProbe {
    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("region-dir structure-index-dir");
        Path source=Path.of(args[0]).toRealPath(),index=Path.of(args[1]).toRealPath();
        if(source.startsWith(index)||index.startsWith(source))throw new IllegalArgumentException("disjoint inputs");
        var store=new StructureIndex(index);
        long chunks=0,proto=0,exact=0,approx=0;
        var starts=new HashSet<StructureIndex.Start>();
        try(var files=Files.list(source)){
            for(Path p:files.filter(f->f.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList()){
                String[] fields=p.getFileName().toString().split("\\.");
                try(var reader=new AnvilRegionReader(p,Integer.parseInt(fields[1]),Integer.parseInt(fields[2]))){
                    for(var c:reader.discover()){
                        SavedChunkSurface.Snapshot snap;
                        try{snap=reader.loadFrozenSurface(c,-64,384);}
                        catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;continue;}
                        if(!store.matches(c.x(),c.z(),snap.starts()))throw new AssertionError("persisted starts mismatch "+c.x()+","+c.z());
                        chunks++;starts.addAll(snap.starts());
                    }
                }
            }
        }
        for(var s:starts){
            if(s.exactCenter())exact++;else approx++;
            var result=store.query(new StructureIndex.Bounds(Math.floorDiv(s.x(),16),Math.floorDiv(s.z(),16),Math.floorDiv(s.x(),16),Math.floorDiv(s.z(),16)));
            if(result.limited()||!result.starts().contains(s))throw new AssertionError("spatial lookup missing "+s);
        }
        if(chunks==0||starts.isEmpty())throw new AssertionError("fixture lacks complete chunks or starts");
        System.out.printf("PASS chunks=%d proto=%d distinctStarts=%d exact=%d approximate=%d types=%d spatialLookups=%d%n",
            chunks,proto,starts.size(),exact,approx,starts.stream().map(StructureIndex.Start::type).distinct().count(),starts.size());
    }
}
