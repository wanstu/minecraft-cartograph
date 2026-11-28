package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Entry;

/** Real Anvil to durable geography with explicit benchmark-only colors. */
public final class ArchiveBulkProbe{
    static FreshRegionBuilder.Columns map(SavedChunkSurface.Snapshot snapshot){
        var features=new FeatureDictionary.Feature[256];
        int[] surface=new int[256],ground=new int[256];
        char[] depth=new char[256],r=new char[256],g=new char[256],b=new char[256];
        var cols=snapshot.columns();
        Map<String,Map<String,FeatureDictionary.Feature>> local=new HashMap<>();
        for(int i=0;i<256;i++){
            var c=cols[i];if(c==null)continue;
            features[i]=local.computeIfAbsent(c.material(),k->new HashMap<>()).computeIfAbsent(c.biome(),k->new FeatureDictionary.Feature(c.material(),k,FeatureDictionary.Terrain.OTHER));
            surface[i]=c.surfaceY();ground[i]=c.reliefY();r[i]=1;g[i]=2;b[i]=3;
        }
        return new FreshRegionBuilder.Columns(features,surface,ground,depth,r,g,b);
    }
    public static void main(String[] args)throws Exception{
        Path input=Path.of(args[0]),target=Path.of(args[1]);int workers=Integer.parseInt(args[2]);
        long start=System.nanoTime();
        var result=OfflineRegionBackfill.buildAll(input,target,-64,384,workers,ArchiveBulkProbe::map);
        double elapsed=(System.nanoTime()-start)/1e9;
        long size;
        try(var files=Files.walk(target)){size=files.filter(Files::isRegularFile).mapToLong(p->{try{return Files.size(p);}catch(IOException e){throw new UncheckedIOException(e);}}).sum();}
        long verify=System.nanoTime(),chunks=0,columns=0;
        try(var files=Files.list(input)){
            for(var path:files.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList()){
                if(Files.size(path)==0)continue;
                String[] p=path.getFileName().toString().split("\\.");
                int rx=Integer.parseInt(p[1]),rz=Integer.parseInt(p[2]);
                var id=new RegionShard.Id(Math.floorDiv(rx,2),Math.floorDiv(rz,2));
                var shard=new RegionShard(target,id,8,8*1024*1024);
                try(var reader=new AnvilRegionReader(path,rx,rz)){
                    for(var c:reader.discover()){
                        SavedChunkSurface.Snapshot s;
                        try{s=SavedChunkSurface.decode(reader.load(c).nbt(),c.x(),c.z(),-64,384);}
                        catch(SavedChunkSurface.NotFullyGeneratedException ex){continue;}
                        Entry[] expected=map(s).toEntries();
                        for(int i=0;i<256;i++){
                            var cell=new GeographicPyramid.Cell(0,c.x()*16+(i&15),c.z()*16+(i>>>4));
                            if(!Objects.equals(expected[i],shard.get(cell)))throw new AssertionError("persisted mismatch "+cell);
                            if(expected[i]!=null)columns++;
                        }
                        chunks++;
                    }
                }
            }
        }
        if(chunks!=result.chunks())throw new AssertionError("chunk count mismatch");
        System.out.printf(Locale.ROOT,"workers=%d shards=%d chunks=%d columns=%d seconds=%.3f chunks/s=%.1f pages=%d bytes=%d verifySeconds=%.3f sourceMs=%.1f mergeMs=%.1f encodeMs=%.1f commitMs=%.1f mapper=benchmark-only%n",workers,result.shards(),chunks,columns,elapsed,chunks/elapsed,result.pages(),size,(System.nanoTime()-verify)/1e9,result.sourceNanos()/1e6,result.mergeNanos()/1e6,result.encodeNanos()/1e6,result.commitNanos()/1e6);
    }
}