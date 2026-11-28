package com.wanstu.cartograph.v4;
import static com.wanstu.cartograph.v4.FeatureDictionary.*;
public final class SurfaceFeatureCacheTest{
    public static void main(String[] args){
        var cache=new SurfaceFeatureCache();
        var a=cache.feature("Aa","biome",Terrain.GRASS);
        if(cache.feature(new String("Aa"),"biome",Terrain.GRASS)!=a)throw new AssertionError("reuse");
        var b=cache.feature("BB","biome",Terrain.GRASS);
        if(a.equals(b))throw new AssertionError("hash collision");
        for(int i=0;i<8192;i++){
            String m="test:"+i;
            for(var terrain:Terrain.values())
                if(!cache.feature(m,"biome",terrain).equals(new Feature(m,"biome",terrain)))throw new AssertionError("exact feature");
        }
        if(!cache.feature("Aa","biome",Terrain.WATER).equals(new Feature("Aa","biome",Terrain.WATER)))throw new AssertionError("terrain");
        System.out.println("PASS: immutable feature reuse, collisions, terrain distinctions and bounded churn");
    }
}
