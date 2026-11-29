package com.wanstu.cartograph.v4;
import java.nio.file.*;
import java.util.*;
/** Reopen a disposable copy of real runtime geography and compare exact
 * source material/biome/surface/relief facts for frozen, unchanged regions.
 * Does not certify color/depth, structures, LODs, or live-modified regions. */
public final class RuntimeArchiveParity{
    public static void main(String[] args)throws Exception{
        if(args.length<2)throw new IllegalArgumentException("Usage: source-region-dir copied-geography-dimension [excluded-region-name ...]");
        Path source=Path.of(args[0]).toRealPath(),geo=Path.of(args[1]).toRealPath();
        if(source.startsWith(geo)||geo.startsWith(source))throw new IllegalArgumentException("Overlapping source and geography");
        Set<String> excluded=new HashSet<>(Arrays.asList(args).subList(2,args.length));
        long chunks=0,columns=0,proto=0,missing=0,different=0;
        long t=System.nanoTime();
        try(var files=Files.list(source)){
            for(Path path:files.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList()){
                if(excluded.contains(path.getFileName().toString()))continue;
                String[] p=path.getFileName().toString().split("\\.");
                int rx=Integer.parseInt(p[1]),rz=Integer.parseInt(p[2]);
                var id=new RegionShard.Id(Math.floorDiv(rx,2),Math.floorDiv(rz,2));
                if(!Files.isDirectory(id.directory(geo)))throw new AssertionError("Missing persisted shard "+id);
                var shard=new RegionShard(geo,id,8,8*1024*1024);
                try(var reader=new AnvilRegionReader(path,rx,rz)){
                    for(var c:reader.discover()){
                        SavedChunkSurface.Snapshot s;
                        try{s=reader.loadFrozenSurface(c,-64,384);}
                        catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;continue;}
                        chunks++;
                        for(int i=0;i<256;i++){
                            var col=s.column(i);
                            var cell=new GeographicPyramid.Cell(0,c.x()*16+(i&15),c.z()*16+(i>>>4));
                            var actual=shard.get(cell);
                            if(col==null){if(actual!=null)different++;continue;}
                            columns++;
                            if(actual==null){missing++;continue;}
                            var st=actual.stats();var feature=actual.feature();
                            boolean groundKnown=col.reliefY()!=GeographicPyramid.UNKNOWN_HEIGHT;
                            if(feature==null||!feature.materialKey().equals(col.material())||!feature.biomeKey().equals(col.biome())||
                                st.known()!=1||st.surfaceCount()!=1||st.surfaceSum()!=col.surfaceY()||
                                st.groundCount()!=(groundKnown?1:0)||st.groundSum()!=(groundKnown?col.reliefY():0)){
                                different++;if(different<=3)System.out.println("Mismatch "+cell+" "+col+" "+actual);
                            }
                        }
                    }
                }
            }
        }
        System.out.printf(Locale.ROOT,"reopened chunks=%d proto=%d columns=%d missing=%d different=%d seconds=%.3f%n",chunks,proto,columns,missing,different,(System.nanoTime()-t)/1e9);
        if(chunks==0||missing>0||different>0)throw new AssertionError("runtime archive parity failed");
    }
}
