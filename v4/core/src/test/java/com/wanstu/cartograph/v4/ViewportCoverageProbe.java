package com.wanstu.cartograph.v4;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;
/** Independent frozen-source census for coarse map pages; compare to stopped geography copy. */
public final class ViewportCoverageProbe {
    public static void main(String[] args)throws IOException{
        Path regions=Path.of(args[0]),geo=Path.of(args[1]);
        var camera=new MapCamera(Double.parseDouble(args[2]),280,Double.parseDouble(args[3]),Double.parseDouble(args[4]),0,90);
        var plan=new MapProjection(camera).plan(Integer.parseInt(args[5]),Integer.parseInt(args[6]),-64,320,384);
        var expected=new LinkedHashMap<Key,long[]>();
        for(var k:plan.keys())expected.put(k,new long[1024]);
        int span=2<<plan.lod(),cell=1<<plan.lod();
        long full=0,proto=0,errors=0;
        var files=new TreeSet<Path>();
        for(var k:expected.keySet()){
            for(int rz=Math.floorDiv(k.z()*span,32);rz<=Math.floorDiv((k.z()+1)*span-1,32);rz++)
                for(int rx=Math.floorDiv(k.x()*span,32);rx<=Math.floorDiv((k.x()+1)*span-1,32);rx++){
                    var f=regions.resolve("r."+rx+"."+rz+".mca");if(Files.isRegularFile(f))files.add(f);
                }
        }
        for(var f:files){
            String[] parts=f.getFileName().toString().split("\\.");
            try(var reader=new AnvilRegionReader(f,Integer.parseInt(parts[1]),Integer.parseInt(parts[2]))){
                for(var c:reader.discover()){
                    var key=new Key(plan.lod(),Math.floorDiv(c.x(),span),Math.floorDiv(c.z(),span));
                    var counts=expected.get(key);if(counts==null)continue;
                    try{
                        var snap=reader.loadFrozenSurface(c,-64,384);full++;
                        int ox=Math.floorMod(c.x(),span)*16,oz=Math.floorMod(c.z(),span)*16;
                        for(int j=0;j<16;j++)for(int i=0;i<16;i++)
                            if(snap.column(j*16+i)!=null)counts[((oz+j)/cell)*32+(ox+i)/cell]++;
                    }catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;}
                    catch(IOException ex){errors++;System.err.println("SOURCE "+c.x()+","+c.z()+": "+ex);}
                }
            }
        }
        var world=new WorldGeography(geo,16,128,64L<<20,128L<<20);
        long columns=0,missing=0,extra=0,occupied=0,rasterMissing=0;
        for(var item:expected.entrySet()){
            var page=world.read(item.getKey());var raster=MapRaster.build(page);
            long area=(long)cell*cell;
            for(int i=0;i<1024;i++){
                long n=item.getValue()[i];var entry=page.data().entryAt(i);
                long actual=entry==null?0:entry.stats().known();
                columns+=n;missing+=Math.max(0,n-actual);extra+=Math.max(0,actual-n);
                if(n>0){occupied++;long alpha=Math.max(1,(n*255+area/2)/area);if(raster.coverage(i)<alpha)rasterMissing++;}
            }
        }
        System.out.printf(Locale.ROOT,"lod=%d pages=%d sourceRegions=%d full=%d proto=%d expectedColumns=%d missingColumns=%d extraColumns=%d occupiedCells=%d rasterMissingCells=%d errors=%d%n",
            plan.lod(),plan.keys().size(),files.size(),full,proto,columns,missing,extra,occupied,rasterMissing,errors);
        if(columns==0||missing!=0||rasterMissing!=0||errors!=0)throw new IllegalStateException("Viewport coverage gate failed");
    }
}
