package com.wanstu.cartograph.v4;

/** Worker-confined bounded reuse of immutable material/biome/terrain triples.
 * A collision replaces a slot; it can never substitute a different feature. */
public final class SurfaceFeatureCache {
    private static final int SIZE=512;
    private final FeatureDictionary.Feature[] slots=new FeatureDictionary.Feature[SIZE];
    public FeatureDictionary.Feature feature(String material,String biome,FeatureDictionary.Terrain terrain){
        int hash=31*(31*material.hashCode()+biome.hashCode())+terrain.ordinal();
        int slot=(hash^(hash>>>16))&(SIZE-1);
        var f=slots[slot];
        if(f!=null&&f.terrain()==terrain&&f.materialKey().equals(material)&&f.biomeKey().equals(biome))return f;
        f=new FeatureDictionary.Feature(material,biome,terrain);slots[slot]=f;return f;
    }
}
