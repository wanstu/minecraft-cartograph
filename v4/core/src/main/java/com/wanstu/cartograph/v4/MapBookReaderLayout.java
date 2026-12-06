package com.wanstu.cartograph.v4;

/** Logical GUI layout only; the same page aperture drives rendering and marker hit tests. */
public record MapBookReaderLayout(MapHudLayout.Rect page,MapHudLayout.Rect resources,
    MapHudLayout.Rect previous,MapHudLayout.Rect next,MapHudLayout.Rect settings,
    MapHudLayout.Rect progress,int pageTextY,int coverageY,int headerHeight,int footerTop) {
    public MapHudLayout.Rect index(int width,int height){
        return height>=100&&width>=100?new MapHudLayout.Rect(width/2-40,height-25,80,20):new MapHudLayout.Rect(0,0,0,0);
    }
    public MapHudLayout.Rect close(int width,int height){
        return width>=160&&height>=100?new MapHudLayout.Rect(width-28,5,22,22):new MapHudLayout.Rect(0,0,0,0);
    }
    public static MapBookReaderLayout of(int w,int h,boolean owner){
        if(w<1||h<1)throw new IllegalArgumentException("Viewport");
        int baseHeader=owner&&w<330&&h>=128?56:32;
        int header=baseHeader;
        int footer=Math.max(header,h-48);
        int available=Math.max(0,footer-header-12);
        boolean wide=w>=420&&available>=100&&w-144-24>=Math.min(available,w-24);
        boolean compact=!wide&&w>=100&&h>=160;
        if(compact){header+=18;footer=Math.max(header,h-48);available=Math.max(0,footer-header-12);}
        int side=Math.max(0,Math.min(available,w-(wide?144:0)-24));
        int x=(wide?144:0)+(w-(wide?144:0)-side)/2,y=header+(available-side)/2+6;
        var page=new MapHudLayout.Rect(x,y,side,side);
        var none=new MapHudLayout.Rect(0,0,0,0);
        var resources=wide?new MapHudLayout.Rect(8,header+6,128,Math.min(100,available)):compact?new MapHudLayout.Rect(6,baseHeader,w-12,16):none;
        int center=w/2,button=Math.min(32,Math.max(0,(w-86)/2));
        int navY=h-25;
        var previous=h>=100&&button>=12?new MapHudLayout.Rect(center-43-button,navY,button,20):none;
        var next=h>=100&&button>=12?new MapHudLayout.Rect(center+43,navY,button,20):none;
        var settings=owner&&h>=128&&w>=100?(w>=330?new MapHudLayout.Rect(6,navY,78,20):new MapHudLayout.Rect(center-39,32,78,20)):none;
        int progressWidth=Math.max(0,Math.min(w-24,Math.min(200,side)));
        var progress=side>=16?new MapHudLayout.Rect(center-progressWidth/2,footer+15,progressWidth,4):none;
        return new MapBookReaderLayout(page,resources,previous,next,settings,progress,h-19,footer+3,header,footer);
    }
}
