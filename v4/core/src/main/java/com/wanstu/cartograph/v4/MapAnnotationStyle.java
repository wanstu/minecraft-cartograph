package com.wanstu.cartograph.v4;

/** Source-neutral annotation styling. A map style selects ink, not stored geometry. */
public final class MapAnnotationStyle {
    private MapAnnotationStyle(){}
    public static boolean hand(MapRaster.Style s){
        return s==MapRaster.Style.HAND_MODERN||s==MapRaster.Style.HAND_ANCIENT||s==MapRaster.Style.HAND_ANIME||s==MapRaster.Style.BOOK_MONOCHROME;
    }
    private static int mix(int a,int b,double t){
        int r=(int)Math.round((a>>16&255)*(1-t)+(b>>16&255)*t);
        int g=(int)Math.round((a>>8&255)*(1-t)+(b>>8&255)*t);
        int bl=(int)Math.round((a&255)*(1-t)+(b&255)*t);
        return r<<16|g<<8|bl;
    }
    public static int iconInk(MapRaster.Style s,int rgb,boolean hidden){
        int ink=hand(s)?mix(rgb,s==MapRaster.Style.HAND_ANCIENT?0x49311c:0x24352c,.65):mix(rgb,0xffffff,.23);
        return MapAnnotationMotion.alpha(ink,hidden?145:255);
    }
    public static int halo(MapRaster.Style s,boolean hidden){
        return MapAnnotationMotion.alpha(hand(s)?0xf4ead1:0x15202b,hidden?90:205);
    }
    public static int labelInk(MapRaster.Style s,int rgb,boolean region,boolean hidden){
        int ink=hand(s)?mix(region?rgb:0x384338,0x30271d,.48):region?mix(rgb,0xffffff,.48):0xf7fbff;
        return MapAnnotationMotion.alpha(ink,hidden?160:255);
    }
    public static int regionEdge(MapRaster.Style s,int rgb){
        return MapAnnotationMotion.alpha(hand(s)?mix(rgb,0x42311e,.55):mix(rgb,0xffffff,.15),hand(s)?210:180);
    }
    public static int regionFill(MapRaster.Style s,int rgb,double x,double z){
        if(!hand(s))return MapAnnotationMotion.alpha(rgb,27);
        // Smooth world-position tone; identical vertices produce identical tones across triangles.
        double tone=.48+.13*Math.sin(x*.047+z*.021)+.09*Math.cos(z*.035-x*.011);
        return MapAnnotationMotion.alpha(mix(rgb,0xe9d5a4,tone),43);
    }
    /** Fixed world-space bend. Endpoints remain exact. No per-frame random numbers. */
    public static double edgeBend(double x0,double z0,double x1,double z1){
        double length=Math.hypot(x1-x0,z1-z0);
        if(length==0)return 0;
        return Math.min(1.2,length*.025)*Math.sin((x0+x1)*.071+(z0+z1)*.113);
    }
}
