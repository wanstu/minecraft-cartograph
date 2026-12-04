package com.wanstu.cartograph.v4;

/** Shared UI chrome, independent of the terrain style and atlas resource masks. */
public final class MapUiPalette {
    private MapUiPalette(){}
    public static final int BACKGROUND=0xff172126, PANEL=0xff202d33, HEADER=0xff283a41,
        CONTROL=0xff2b3c43, HOVER=0xff3d5258, SELECTED=0xff365b59, BORDER=0xff52696c,
        ACCENT=0xff9dc6b3, TEXT=0xffeaf2ee, MUTED=0xffb2c5c3, DISABLED=0xff71888a,
        ERROR=0xffffa6a0, PAPER_FRAME=0xffbba681, PAPER_EDGE=0xffe4d3ad,
        TRACK=0xff34454a, SURVEY=0xffb9b09c, COLOR=0xff9dc6b3;
    public static int progress(int width,int count,int total){
        if(width<0||total<=0)throw new IllegalArgumentException("Progress bounds");
        return (int)((long)width*Math.max(0,Math.min(count,total))/total);
    }
}
