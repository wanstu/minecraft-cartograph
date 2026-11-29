package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

/** Independent coordinate/height oracle for an already-persisted disposable real archive sample.
 * The input store is copied by the caller: overview reads may persist derived pages.
 * No claim about native color mapping or GPU output. */
public final class RealArchiveOverviewProbe {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static WorldGeography open(Path root)throws Exception{
        return new WorldGeography(root,2,8,4L*1024*1024,4L*1024*1024);
    }
    private static long[] accumulate(Map<Key,long[]> pages,int lod,int x,int z){
        int scale=1<<lod;
        int cx=Math.floorDiv(x,scale),cz=Math.floorDiv(z,scale);
        return pages.computeIfAbsent(new Key(lod,Math.floorDiv(cx,32),Math.floorDiv(cz,32)),k->new long[5120]);
    }
    private static int offset(int lod,int x,int z){
        return 5*(Math.floorMod(Math.floorDiv(z,1<<lod),32)*32+Math.floorMod(Math.floorDiv(x,1<<lod),32));
    }
    private static void compare(WorldGeography w,Key key,long[] expected,boolean raster)throws Exception{
        var rendered=w.read(key);
        var page=rendered.data();
        var image=raster?MapRaster.build(rendered):null;
        long area=1L<<(2*key.lod());
        for(int i=0;i<1024;i++){
            int j=i*5;
            long n=expected[j],sc=expected[j+1],ss=expected[j+2],gc=expected[j+3],gs=expected[j+4];
            var e=page.entryAt(i);
            check((e==null)==(n==0),"presence "+key+" slot "+i);
            if(n!=0){
                var a=e.stats();
                check(a.known()==n&&a.surfaceCount()==sc&&a.surfaceSum()==ss&&a.groundCount()==gc&&a.groundSum()==gs,
                    "aggregate "+key+" slot "+i);
            }
            if(image==null)continue;
            int alpha=n==0?0:(int)Math.max(1,(n*255+area/2)/area);
            check(image.coverage(i)==alpha,"coverage "+key+" slot "+i);
            check(image.completeSurface(i)==(sc==area)&&image.completeGround(i)==(gc==area),"completeness "+key+" slot "+i);
            check(sc==0?Float.isNaN(image.surface(i)):image.surface(i)==(float)((double)ss/sc),"surface "+key+" slot "+i);
            check(gc==0?Float.isNaN(image.ground(i)):image.ground(i)==(float)((double)gs/gc),"ground "+key+" slot "+i);
            for(var style:MapRaster.Style.values()){
                int display=alpha==0?0:key.lod()>=7?Math.max(alpha,96):alpha;
                check((image.argb(style,i)>>>24)==display,"style alpha "+style+" "+key+" slot "+i);
            }
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("source-region-dir disposable-geography-copy");
        Path source=Path.of(args[0]).toRealPath(),root=Path.of(args[1]).toRealPath();
        check(!source.startsWith(root)&&!root.startsWith(source),"disjoint source and store");
        var pages=new HashMap<Key,long[]>();
        long chunks=0,columns=0,proto=0;
        try(var files=Files.list(source)){
            for(var p:files.filter(f->f.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList()){
                String[] name=p.getFileName().toString().split("\\.");
                try(var reader=new AnvilRegionReader(p,Integer.parseInt(name[1]),Integer.parseInt(name[2]))){
                    for(var c:reader.discover()){
                        SavedChunkSurface.Snapshot s;
                        try{s=reader.loadFrozenSurface(c,-64,384);}
                        catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;continue;}
                        chunks++;
                        for(int i=0;i<256;i++){
                            var col=s.column(i);if(col==null)continue;columns++;
                            int x=c.x()*16+(i&15),z=c.z()*16+(i>>>4);
                            for(int lod=0;lod<=10;lod++){
                                long[] a=accumulate(pages,lod,x,z);int j=offset(lod,x,z);
                                a[j]++;
                                if(col.surfaceY()!=GeographicPyramid.UNKNOWN_HEIGHT){a[j+1]++;a[j+2]+=col.surfaceY();}
                                if(col.reliefY()!=GeographicPyramid.UNKNOWN_HEIGHT){a[j+3]++;a[j+4]+=col.reliefY();}
                            }
                        }
                    }
                }
            }
        }
        check(chunks>0&&columns>0,"nonempty sample");
        var keys=pages.keySet().stream().sorted(Comparator.comparingInt(Key::lod).thenComparingInt(Key::x).thenComparingInt(Key::z)).toList();
        var w=open(root);
        for(int lod=0;lod<=10;lod++){
            long count=0;int n=0;
            for(Key k:keys)if(k.lod()==lod){
                var a=pages.get(k);
                for(int i=0;i<a.length;i+=5)count+=a[i];
                compare(w,k,a,true);n++;
            }
            check(count==columns&&n>0,"LOD conservation "+lod);
            // Far page deliberately outside the sample: no seed-based prediction.
            var empty=new Key(lod,200,200);
            check(!pages.containsKey(empty),"empty fixture");
            compare(w,empty,new long[5120],true);
            System.out.printf("LOD%d pages=%d known=%d empty-sentinel=PASS%n",lod,n,count);
        }
        var reopened=open(root);int coarse=0;
        for(Key k:keys)if(k.lod()>=6){
            compare(reopened,k,pages.get(k),false);coarse++;
        }
        var m=reopened.metrics();
        check(m.overviewHits()==coarse&&m.sourceReads()==0&&m.assemblies()==0,"cold overview reuse "+m);
        System.out.printf("PASS chunks=%d proto=%d columns=%d pages=%d reopenedOverviewHits=%d sourceReads=%d assemblies=%d%n",
            chunks,proto,columns,pages.size(),m.overviewHits(),m.sourceReads(),m.assemblies());
    }
}
