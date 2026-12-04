package com.wanstu.cartograph.v4;

/** Shared UI chrome, independent of the terrain style and atlas resource masks. */
public final class MapUiPalette {
    private MapUiPalette(){}
    public static final int BACKGROUND=0xff172126, PANEL=0xff202d33, HEADER=0xff283a41,
        CONTROL=0xff2b3c43, HOVER=0xff3d5258, SELECTED=0xff365b59, BORDER=0xff52696c,
        ACCENT=0xff9dc6b3, TEXT=0xffeaf2ee, MUTED=0xffb2c5c3, DISABLED=0xff71888a,
        ERROR=0xffffa6a0, PAPER_FRAME=0xffbba681, PAPER_EDGE=0xffe4d3ad,
        TRACK=0xff34454a, SURVEY=0xffb9b09c, COLOR=0xff9dc6b3;
    public enum Role { BACKGROUND,PANEL,HEADER,CONTROL,HOVER,SELECTED,BORDER,ACCENT,TEXT,MUTED,DISABLED,ERROR,PAPER_FRAME,PAPER_EDGE,TRACK,SURVEY,COLOR }
    public enum Theme {
        FOREST(BACKGROUND,PANEL,HEADER,CONTROL,HOVER,SELECTED,BORDER,ACCENT,TEXT,MUTED,DISABLED,ERROR,PAPER_FRAME,PAPER_EDGE,TRACK,SURVEY,COLOR),
        SLATE(0xff19212d,0xff242e3e,0xff303f53,0xff324359,0xff465a72,0xff355877,0xff627b98,0xffa8d1ff,0xfff0f5ff,0xffbdcbdc,0xff889aaf,0xffffaaa8,PAPER_FRAME,PAPER_EDGE,0xff39485a,SURVEY,0xffa8d1ff),
        EARTH(0xff29251f,0xff383127,0xff473b2d,0xff4a3e31,0xff625240,0xff695535,0xff85725a,0xffe7c68a,0xfffff2dc,0xffd5c5ae,0xffa3927d,0xffffb09e,PAPER_FRAME,PAPER_EDGE,0xff514737,SURVEY,0xffe7c68a);
        private final int[] colors;
        Theme(int... colors){
            if(colors.length!=Role.values().length)throw new IllegalArgumentException("Palette roles");
            this.colors=colors;
        }
        public int color(Role role){return colors[role.ordinal()];}
        public Theme next(){var all=values();return all[(ordinal()+1)%all.length];}
    }
    public static int progress(int width,int count,int total){
        if(width<0||total<=0)throw new IllegalArgumentException("Progress bounds");
        return (int)((long)width*Math.max(0,Math.min(count,total))/total);
    }
}
