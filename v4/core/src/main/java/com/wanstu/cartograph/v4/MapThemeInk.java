package com.wanstu.cartograph.v4;
/** Small presentation-only constants shared by label and shore overlays. */
public final class MapThemeInk {
    private MapThemeInk(){}
    public static int labelBackground(MapRaster.Style style){
        return switch(style){
            case SATELLITE_MODERN,HAND_MODERN,BOOK_MONOCHROME->0x981b2329;
            case SATELLITE_ANCIENT,HAND_ANCIENT->0xaa35291e;
            case HAND_ANIME->0xa5293041;
        };
    }
    public static int shoreColor(MapRaster.Style style){
        return switch(style){
            case HAND_MODERN->0xc23d7187;
            case HAND_ANCIENT->0xde65533d;
            case HAND_ANIME->0xcd397eaa;
            default->0;
        };
    }
}
