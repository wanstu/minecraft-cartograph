package com.wanstu.cartograph.v4;

/** Tooltip coordinates in the same logical space as scaled UI widgets. */
public final class MapTooltipLayout {
    public static final int PAD=5,LINE=11,MARGIN=3;
    private MapTooltipLayout(){}
    public static int textWidth(int width){return Math.max(0,Math.min(240,width-2*MARGIN-2*PAD));}
    public static int maxLines(int height){return Math.max(0,(height-2*MARGIN-2*PAD)/LINE);}
    public static MapHudLayout.Rect place(int width,int height,int mouseX,int mouseY,int textWidth,int lines){
        int w=Math.min(Math.max(0,width-2*MARGIN),Math.max(0,textWidth)+2*PAD);
        int h=Math.min(Math.max(0,height-2*MARGIN),Math.max(0,lines)*LINE+2*PAD);
        int x=mouseX+12,y=mouseY+10;
        if(x+w>width-MARGIN)x=mouseX-w-12;
        if(y+h>height-MARGIN)y=mouseY-h-10;
        return new MapHudLayout.Rect(Math.max(MARGIN,Math.min(width-MARGIN-w,x)),
            Math.max(MARGIN,Math.min(height-MARGIN-h,y)),w,h);
    }
}
