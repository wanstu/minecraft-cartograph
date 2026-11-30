package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
public final class RasterFactReuseTest {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        var land=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        var water=new FeatureDictionary.Feature("minecraft:water","minecraft:river",FeatureDictionary.Terrain.WATER);
        var a=Entry.leaf(land,70,68,0,100,200,300);
        var b=Entry.leaf(water,70,63,7,400,500,600);
        for(int lod=0;lod<=10;lod++){
            Map<Integer,Entry> shared=new HashMap<>(),distinct=new HashMap<>();
            for(int i=0;i<1024;i++){
                if(i%19==0)continue;
                Entry source=i/32%3==0?b:a;
                var s=source.stats();
                var ag=new Aggregate(s.known(),s.surfaceCount(),s.groundCount(),s.surfaceSum(),s.groundSum(),s.redSum(),s.greenSum(),s.blueSum(),s.wetCount(),s.depthSum(),s.minGround(),s.maxGround(),s.histogram());
                shared.put(i,lod==0?source:new Entry(s,null));
                distinct.put(i,new Entry(ag,lod==0?source.feature():null));
            }
            var key=new Key(lod,-1,2);
            var x=MapRaster.build(new WorldGeography.RenderPage(1,new Page(key,1,shared)));
            var y=MapRaster.build(new WorldGeography.RenderPage(1,new Page(key,1,distinct)));
            for(int i=0;i<1024;i++){
                for(var style:MapRaster.Style.values())check(x.argb(style,i)==y.argb(style,i),"style "+lod+" "+i);
                check(Float.floatToIntBits(x.surface(i))==Float.floatToIntBits(y.surface(i))&&Float.floatToIntBits(x.ground(i))==Float.floatToIntBits(y.ground(i))&&x.coverage(i)==y.coverage(i)&&x.completeGround(i)==y.completeGround(i)&&x.completeSurface(i)==y.completeSurface(i),"channels "+lod+" "+i);
            }
            check(x.landforms().symbols().equals(y.landforms().symbols()),"symbols");
        }
        System.out.println("PASS: identical raster channels and all five styles, shared vs distinct facts, sparse cells, all LODs");
    }
}
