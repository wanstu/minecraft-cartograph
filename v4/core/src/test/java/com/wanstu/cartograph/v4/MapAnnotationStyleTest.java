package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapAnnotationStyleTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        int distinct=0;
        for(var icon:MapIcons.Icon.values()){
            byte[] mask=MapIcons.raster(icon,true);
            check(Arrays.equals(mask,MapIcons.raster(icon,true)),"hand mask deterministic");
            int clear=0,partial=0;
            for(byte b:mask){if(b==0)clear++;else if((b&255)<255)partial++;}
            check(clear>64&&partial>0,"hand mask retains transparency");
            if(!Arrays.equals(mask,MapIcons.raster(icon)))distinct++;
        }
        check(distinct>=MapIcons.Icon.values().length-2,"hand icon bank has distinct brush strokes");
        var hand=MapRaster.Style.HAND_ANCIENT;var sat=MapRaster.Style.SATELLITE_MODERN;
        int rgb=0x8dba71;
        check(MapAnnotationStyle.hand(hand)&&!MapAnnotationStyle.hand(sat),"style split");
        check(MapAnnotationStyle.iconInk(hand,rgb,false)!=MapAnnotationStyle.iconInk(sat,rgb,false),"different icon ink");
        check((MapAnnotationStyle.iconInk(hand,rgb,true)>>>24)<(MapAnnotationStyle.iconInk(hand,rgb,false)>>>24),"occluded marker alpha");
        check(MapAnnotationStyle.regionFill(sat,rgb,1,2)==MapAnnotationStyle.regionFill(sat,rgb,100,300),"satellite solid fill");
        check(MapAnnotationStyle.regionFill(hand,rgb,1,2)!=MapAnnotationStyle.regionFill(hand,rgb,100,300),"world-space hand wash");
        check(MapAnnotationStyle.regionFill(hand,rgb,1,2)==MapAnnotationStyle.regionFill(hand,rgb,1,2),"stable hand wash");
        for(var style:MapRaster.Style.values()){
            int alpha=MapAnnotationStyle.regionFill(style,rgb,1,2)>>>24;
            check(alpha==(MapAnnotationStyle.hand(style)?76:27),"style-specific translucent fill");
        }
        check(MapAnnotationStyle.edgeOffset(0,0,1000,1000,0)==0&&MapAnnotationStyle.edgeOffset(0,0,1000,1000,1)==0,"ink edge exact endpoints");
        double edge=MapAnnotationStyle.edgeOffset(0,0,1000,1000,.37);
        check(Math.abs(edge)<=2.8&&edge==MapAnnotationStyle.edgeOffset(0,0,1000,1000,.37),"bounded deterministic world-space brush");
        check(MapAnnotationStyle.edgeOffset(4,2,4,2,.5)==0,"degenerate edge");


        System.out.println("PASS: "+distinct+" distinct hand-drawn masks, deterministic transparency, source-neutral style, world-space wash and bounded ink edge");
    }
}
