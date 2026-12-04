package com.wanstu.cartograph.v4;

import static com.wanstu.cartograph.v4.RegionPageStore.Aggregate;

/** Artist-defined palettes evaluated from observed, weighted terrain facts.
 * Independent of camera, tile coordinates, style selection and world generation.
 */
final class MapStylePalette {
    private static final int[][] COLORS={
        // OTHER, GRASS, FOREST, ROCK, SAND, WATER, SNOW, BUILT
        // Ancient satellite: muted pigments, recognizable material texture.
        {0xc1aa8c,0xc7b77c,0x7b8656,0xa49681,0xe7c998,0x658b9c,0xf0e6ce,0xa58468},
        // Modern hand-drawn: clear survey-map terrain classes.
        {0xbac3b6,0xa5cc8b,0x548e65,0xa0a7aa,0xe5d4ac,0x579bcb,0xe8f3f6,0xa78d7a},
        // Ancient hand-drawn: ochre parchment, olive woodland, slate-blue water.
        {0xd4bd97,0xdfc995,0x8c955c,0xb69e7c,0xefdbb0,0x8babb7,0xf7ead0,0xb48868},
        // Anime hand-drawn: fresh spring green, violet stone and luminous cyan-blue.
        {0xc6c1c7,0xb6e791,0x42a778,0xb4a5cf,0xf6dcac,0x75c8f2,0xf4f9ff,0xd1a2a4}
    };
    private MapStylePalette(){}
    static int representative(MapRaster.Style style,FeatureDictionary.Terrain terrain){
        // Modern satellite uses observed RGB, not a universal palette. These
        // three representative colors are for the menu swatch only.
        if(style==MapRaster.Style.BOOK_MONOCHROME)return monochrome(representative(MapRaster.Style.SATELLITE_MODERN,terrain));
        if(style==MapRaster.Style.SATELLITE_MODERN)return switch(terrain){
            case GRASS->0x659e36;case FOREST->0x427334;case WATER->0x3f76e4;default->0x8f8f8f;
        };
        return COLORS[style.ordinal()-1][terrain.ordinal()];
    }
    /** Luminance conversion preserves coverage alpha; never creates an observation. */
    static int monochrome(int argb){
        int y=(54*((argb>>>16)&255)+183*((argb>>>8)&255)+19*(argb&255)+128)>>8;
        return (argb&0xff000000)|y*0x010101;
    }
    static int rgb(int r,int g,int b){return r<<16|g<<8|b;}
    private static int shade(int c,double factor){
        return rgb((int)Math.round(((c>>>16)&255)*factor),(int)Math.round(((c>>>8)&255)*factor),(int)Math.round((c&255)*factor));
    }
    private static int mix(int a,int b,double t){
        return rgb((int)Math.round(((a>>>16)&255)*(1-t)+((b>>>16)&255)*t),
            (int)Math.round(((a>>>8)&255)*(1-t)+((b>>>8)&255)*t),
            (int)Math.round((a&255)*(1-t)+(b&255)*t));
    }
    private static int weighted(int[] palette,long[] hist,long known){
        long r=0,g=0,b=0;
        for(int c=0;c<hist.length;c++){
            long n=hist[c];if(n==0)continue;
            int v=palette[c];r+=n*((v>>>16)&255);g+=n*((v>>>8)&255);b+=n*(v&255);
        }
        return rgb((int)((r+known/2)/known),(int)((g+known/2)/known),(int)((b+known/2)/known));
    }
    static void color(int[][] pixels,int slot,int alpha,int satellite,Aggregate a,long[] histogram){
        long known=a.known();
        double wet=(double)a.wetCount()/known;
        // Modulate by water fraction and observed mean water depth, not inferred ocean/river identity.
        double depth=a.wetCount()==0?0:Math.min(1,(double)a.depthSum()/a.wetCount()/16);
        pixels[0][slot]=alpha<<24|shade(satellite,1-.25*wet*depth);
        // Ancient satellite retains material detail and mixes with terrain-specific ink/paper tones.
        // A water cell is never blended into a generic brown paper tint.
        int antique=weighted(COLORS[0],histogram,known);
        pixels[1][slot]=alpha<<24|shade(mix(satellite,antique,.48),1-.23*wet*depth);
        // Only valid ground for every known sample contributes coarse relief contrast. No neighbor reads,
        // no page-local normalization and no invented ridges in unknown areas.
        double roughness=a.groundCount()==known?Math.min(1,((long)a.maxGround()-a.minGround())/48.0):0;
        long land=known-histogram[FeatureDictionary.Terrain.WATER.ordinal()];
        double landRelief=roughness*(double)land/known*(1-wet);
        for(int i=1;i<COLORS.length;i++){
            int c=weighted(COLORS[i],histogram,known);
            double contrast=switch(i){case 1->.13;case 2->.17;default->.10;};
            double water=switch(i){case 1->.27;case 2->.20;default->.31;};
            pixels[i+1][slot]=alpha<<24|shade(c,1-water*wet*depth-contrast*landRelief);
        }
    }
}
