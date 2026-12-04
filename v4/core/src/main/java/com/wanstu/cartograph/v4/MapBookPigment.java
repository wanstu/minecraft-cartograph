package com.wanstu.cartograph.v4;

/** Color coverage never exceeds paid survey coverage. Refilling never re-reads terrain. */
public final class MapBookPigment {
    private MapBookPigment(){}
    public static MapBookInk.State refill(MapBookInk.State old){return MapBookInk.refill(old);}
    public static MapBookInk.State color(MapBookInk.State old,MapBookInk.State survey,int pages){
        return color(old,survey,pages,MapBookResourceRules.PIGMENT_DEFAULT,false);
    }
    public static MapBookInk.State color(MapBookInk.State old,MapBookInk.State survey,int pages,MapBookResourceRules rules,boolean unlocked){
        var state=old;
        for(int p=0;p<MapBookPageLayout.clampPages(pages)&&rules.canSpend(state.balance(),unlocked);p++)
            state=MapBookInk.reveal(state,p,pages,survey.pageMask(p),rules,unlocked);
        return state;
    }
    public static long visibleColor(MapBookInk.State pigment,MapBookInk.State survey,int page){
        return pigment.pageMask(page)&survey.pageMask(page);
    }
    public static int tileBits(long color,int tileIndex){
        if(tileIndex<0||tileIndex>=16)throw new IllegalArgumentException("Atlas tile");
        int shift=tileIndex/4*16+tileIndex%4*2;
        long bits=color>>>shift;
        return (int)((bits&3)|((bits>>>6)&12));
    }
    public static boolean coloredPixel(int tileBits,int pixel){
        if(pixel<0||pixel>=1024)throw new IllegalArgumentException("Atlas pixel");
        return (tileBits&(1<<((pixel/512)*2+(pixel%32)/16)))!=0;
    }
}
