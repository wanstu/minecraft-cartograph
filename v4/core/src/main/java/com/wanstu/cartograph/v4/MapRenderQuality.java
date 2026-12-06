package com.wanstu.cartograph.v4;

import java.util.*;

/** Client presentation only: percentages never modify geographic LOD or coverage. */
public record MapRenderQuality(Preset selected,List<Integer> values) {
    public enum Preset { HIGH, BALANCED, SMOOTH, LOW }
    public static final int LEVELS=11,MIN_PERCENT=25,MAX_PERCENT=200,MAX_PIXELS=16_777_216;
    public record Size(int width,int height){}
    public MapRenderQuality {
        Objects.requireNonNull(selected);values=List.copyOf(values);
        if(values.size()!=Preset.values().length*LEVELS||values.stream().anyMatch(v->v<MIN_PERCENT||v>MAX_PERCENT))
            throw new IllegalArgumentException("Render quality");
    }
    public static int defaults(Preset preset,int lod){
        Objects.checkIndex(lod,LEVELS);
        int[] row=lod<=2?new int[]{125,100,75,50}:lod<=5?new int[]{100,90,70,50}:lod<=7?new int[]{90,80,60,35}:new int[]{80,70,50,35};
        return row[preset.ordinal()];
    }
    public static MapRenderQuality defaults(){
        var values=new ArrayList<Integer>(44);
        for(var p:Preset.values())for(int l=0;l<LEVELS;l++)values.add(defaults(p,l));
        return new MapRenderQuality(Preset.BALANCED,values);
    }
    public int percent(Preset preset,int lod){return values.get(preset.ordinal()*LEVELS+Objects.checkIndex(lod,LEVELS));}
    public int percent(int lod){return percent(selected,lod);}
    public MapRenderQuality select(Preset preset){return new MapRenderQuality(preset,values);}
    public MapRenderQuality with(Preset preset,int lod,int percent){
        var copy=new ArrayList<>(values);copy.set(preset.ordinal()*LEVELS+Objects.checkIndex(lod,LEVELS),percent);
        return new MapRenderQuality(selected,copy);
    }
    public MapRenderQuality reset(Preset preset){
        var copy=new ArrayList<>(values);for(int i=0;i<LEVELS;i++)copy.set(preset.ordinal()*LEVELS+i,defaults(preset,i));
        return new MapRenderQuality(selected,copy);
    }
    /** Both axes scale equally; clamp the extra render target's memory and GPU dimensions. */
    public static Size target(int width,int height,int percent,int maxTexture){
        if(width<1||height<1||percent<MIN_PERCENT||percent>MAX_PERCENT||maxTexture<1)throw new IllegalArgumentException("Target size");
        double factor=Math.min(percent/100.,Math.min((double)maxTexture/Math.max(width,height),Math.sqrt(MAX_PIXELS/((double)width*height))));
        return new Size(Math.max(1,(int)Math.floor(width*factor)),Math.max(1,(int)Math.floor(height*factor)));
    }
}
