package com.wanstu.cartograph.v4;
public final class MapUiPaletteTest {
    public static void main(String[] args){
        for(int width=0;width<=512;width++)for(int ink=0;ink<=64;ink++)for(int color=0;color<=ink;color++){
            int a=MapUiPalette.progress(width,ink,64),b=MapUiPalette.progress(width,color,64);
            if(b<0||b>a||a>width||(ink==64&&a!=width))throw new AssertionError("Progress");
        }
        if(MapUiPalette.progress(100,-1,64)!=0||MapUiPalette.progress(100,65,64)!=100)throw new AssertionError("Clamp");
        System.out.println("PASS: bounded independent survey/color progress");
    }
}
