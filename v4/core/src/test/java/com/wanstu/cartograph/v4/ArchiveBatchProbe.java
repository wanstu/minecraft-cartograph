package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

/** End-to-end synthetic Anvil archive probe; generation is outside the timed import. */
public final class ArchiveBatchProbe{
    static void writeRegion(Path file,int rx,int rz)throws IOException{
        try(var out=new RandomAccessFile(file.toFile(),"rw")){
            out.setLength(8192);int sector=2;
            for(int slot=0;slot<1024;slot++){
                int x=rx*32+slot%32,z=rz*32+slot/32;
                byte[] nbt=SavedChunkSurfaceTest.fixture("minecraft:full",x,z);
                if(Boolean.getBoolean("cartograph.probe.structures"))nbt=SavedChunkSurfaceTest.withStarts(nbt,x,z);
                int sectors=(nbt.length+5+4095)/4096;
                out.setLength((long)(sector+sectors)*4096);
                out.seek(slot*4L);out.writeInt((sector<<8)|sectors);
                out.seek(4096L+slot*4L);out.writeInt(1);
                out.seek(8192L+(sector-2L)*4096);out.writeInt(nbt.length+1);out.writeByte(3);out.write(nbt);
                sector+=sectors;
            }
        }
    }
    static Entry[] map(SavedChunkSurface.Snapshot snapshot){
        Entry[] result=new Entry[256];var columns=snapshot.columns();
        for(int i=0;i<256;i++){
            var c=columns[i];if(c==null)continue;
            result[i]=Entry.leaf(new FeatureDictionary.Feature(c.material(),c.biome(),FeatureDictionary.Terrain.OTHER),
                c.surfaceY(),c.reliefY(),0,1,2,3);
        }
        return result;
    }
    static void delete(Path root)throws IOException{
        if(Files.exists(root))try(var files=Files.walk(root)){
            for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);
        }
    }
    public static void main(String[] args)throws Exception{
        boolean withStructures=Boolean.getBoolean("cartograph.probe.structures");
        Path root=Files.createTempDirectory("cv4-archive-batch-probe-");
        try{
            Path regions=Files.createDirectory(root.resolve("region"));
            writeRegion(regions.resolve("r.-1.-1.mca"),-1,-1);
            writeRegion(regions.resolve("r.0.0.mca"),0,0);
            Path geo=root.resolve("geo");
            var world=new WorldGeography(geo.resolve("world"),4,32,16L*1024*1024,16L*1024*1024);
            var dirty=new SavedDirtyIndex(geo.resolve("dirty"));
            var structures=new StructureIndex(geo.resolve("structures"));
            var gate=new LiveArchiveGate();
            long start=System.nanoTime();ArchiveReconciler.Progress progress;
            try(var archive=new ArchiveReconciler(regions,geo.resolve("source"),-16,16,
                    s->FreshRegionBuilder.Columns.fromEntries(map(s)),structures,()->{})){
                progress=null;
                for(int i=0;i<200;i++){
                    progress=archive.step(world,dirty,gate,32);
                    if(progress.discovered())break;
                }
                if(progress==null||!progress.discovered()||progress.committed()!=2048||progress.sourceErrors()!=0)
                    throw new AssertionError("incomplete archive "+progress);
            }
            double seconds=(System.nanoTime()-start)/1e9;
            var query=structures.query(new StructureIndex.Bounds(-32,-32,31,31));
            int expectedStarts=withStructures?2048:0;
            if(query.starts().size()!=expectedStarts)throw new AssertionError("structure coverage "+query.starts().size());
            if(expectedStarts>0){
                try(var files=Files.list(geo.resolve("structures"))){
                    long count=files.filter(p->p.getFileName().toString().endsWith(".cv4s")).count();
                    if(count!=2)throw new AssertionError("structure region files "+count);
                }
            }
            System.out.printf(Locale.ROOT,"chunks=%d seconds=%.3f chunksPerSecond=%.1f structureStarts=%d mapper=synthetic-full-NBT structures=%s%n",
                progress.committed(),seconds,progress.committed()/seconds,query.starts().size(),withStructures);
        }finally{delete(root);}
    }
}
