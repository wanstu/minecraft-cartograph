package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
public final class MapRaisedGlyphsTest{
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static MapRaster fixture(FeatureDictionary.Feature f,boolean holes){
        var m=new HashMap<Integer,Entry>();
        for(int z=0;z<32;z++)for(int x=0;x<32;x++){
            if(holes&&x==3)continue;
            int surface=70+(x%3);
            m.put(z*32+x,Entry.leaf(f,surface,64,0,10000,20000,10000));
        }
        return MapRaster.build(new WorldGeography.RenderPage(1,new Page(new Key(0,-2,3),1,m)));
    }
    public static void main(String[] args){
        var leaf=new FeatureDictionary.Feature("minecraft:oak_leaves","minecraft:forest",FeatureDictionary.Terrain.FOREST);
        var brick=new FeatureDictionary.Feature("minecraft:stone_bricks","minecraft:plains",FeatureDictionary.Terrain.OTHER);
        int n=0;
        for(var f:List.of(leaf,brick)){
            var full=fixture(f,false);var sparse=fixture(f,true);
            var symbol=full.landforms().symbols().getFirst();
            for(var style:List.of(MapRaster.Style.HAND_MODERN,MapRaster.Style.HAND_ANCIENT,MapRaster.Style.HAND_ANIME)){
                for(var raster:List.of(full,sparse)){
                    int count=MapRaisedGlyphs.emit(raster,symbol,style,(x0,z0,x1,z1,y,c)->{
                        int x=(int)Math.floor((x0+x1)*.5),z=(int)Math.floor((z0+z1)*.5);
                        check(raster.completeSurface(z*32+x),"unknown stroke");
                        check(y==raster.surface(z*32+x),"observed top, not invented height");
                        check(Math.abs(x1-x0)<=1.0000001&&Math.abs(z1-z0)<=1.0000001,"cell clipping");
                    });
                    check(count>0&&count<=MapRaisedGlyphs.MAX_SEGMENTS_PER_SYMBOL,"bounded strokes");
                    n+=count;
                }
                check(MapRaisedGlyphs.emit(full,symbol,MapRaster.Style.SATELLITE_MODERN,(a,b,c,d,e,g)->{})==0,"satellite unchanged");
            }
        }
        System.out.println("PASS: "+n+" raised glyph segments on measured tops, unknown gaps and bounded geometry");
    }
}
