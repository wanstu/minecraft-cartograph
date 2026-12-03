package com.wanstu.cartograph.v4;

/** Small local-space line glyphs; all vertices stay inside the symbol's observed 8x8 footprint. */
public final class MapLandformGlyphs {
    private MapLandformGlyphs(){}
    @FunctionalInterface public interface Line {void emit(double x0,double z0,double x1,double z1,int argb);}
    // Each stroke is an independent polyline. No connector between branches,
    // mountain ridges or trunks. All stay within the measured 8x8 footprint.
    private static final double[][][][] STROKES={
        { // Modern survey: clean angular conifer, contour-like hill, ridge
            {{-1.5,.3,0,-1.7,1.5,.3,-1.5,.3},{0,.3,0,1.55},{-.75,-.65,.75,-.65}},
            {{-2,1,-.8,-.45,0,-1.15,.8,-.45,2,1},{-1.15,1,0,.15,1.15,1}},
            {{-2,1,0,-2,2,1},{0,-2,.3,-.25,1.2,.5},{-.8,-.8,0,-.35,.65,-.8}},
            {{-1.4,-1.4,1.4,-1.4,1.4,1.4,-1.4,1.4,-1.4,-1.4},{-1.4,0,1.4,0},{0,-1.4,0,1.4}}
        },
        { // Ancient ink: irregular tree crown, hachures and asymmetric ridge
            {{-1.65,.3,-1.2,-.9,-.2,-1.7,.95,-1.15,1.55,.25,.6,.55,-1.65,.3},{-.05,.5,-.15,1.65},{-.9,-.65,-.45,-.05}},
            {{-2,1,-.9,-.25,.15,-1.3,1.1,-.35,2,1},{-.6,-.1,-1.05,.85},{.1,.2,-.3,1.1}},
            {{-2,1,-.4,-1.9,.35,-.85,1,-1.25,2,1},{-.4,-1.9,-.2,-.15,.4,.85},{-.85,-.55,-1.3,.6}},
            {{-1.4,-1.4,1.4,-1.4,1.4,1.4,-1.4,1.4,-1.4,-1.4},{-1.4,-.7,.7,1.4},{-.7,-1.4,1.4,.7}}
        },
        { // Anime: rounded crown, soft hill and snowcap
            {{-1.65,.2,-1.55,-.85,-.55,-1.6,.55,-1.6,1.55,-.85,1.65,.2,.75,.7,-.75,.7,-1.65,.2},{0,.7,0,1.55}},
            {{-2,1,-1.25,-.35,0,-1.25,1.25,-.35,2,1},{-.85,.4,0,.05,.85,.4}},
            {{-2,1,0,-2,2,1},{-1,-.5,-.45,-.05,0,-.55,.45,-.05,1,-.5}},
            {{-1.4,-1.4,1.4,-1.4,1.4,1.4,-1.4,1.4,-1.4,-1.4},{-.8,-.8,.8,-.8,.8,.8,-.8,.8,-.8,-.8}}
        }
    };
    public static void emit(MapLandforms.Symbol symbol,MapRaster.Style style,Line line){
        int variant=switch(style){case HAND_MODERN->0;case HAND_ANCIENT->1;case HAND_ANIME->2;default->-1;};
        if(variant<0)return;
        int color=symbol.kind()==MapLandforms.Kind.CONSTRUCTED?switch(style){
            case HAND_MODERN->0xd1785949;case HAND_ANCIENT->0xe0875f3c;case HAND_ANIME->0xd19f6478;default->0;
        }:switch(style){
            case HAND_MODERN->symbol.kind()==MapLandforms.Kind.CANOPY?0xcf3b6647:0xc15b6261;
            case HAND_ANCIENT->symbol.kind()==MapLandforms.Kind.CANOPY?0xe0606947:0xd06e5943;
            case HAND_ANIME->symbol.kind()==MapLandforms.Kind.CANOPY?0xd2317655:0xc675648b;
            default->0;
        };
        double[][] strokes=STROKES[variant][symbol.kind().ordinal()];
        double x=symbol.x()+.5,z=symbol.z()+.5;
        for(double[] points:strokes)for(int i=2;i<points.length;i+=2)line.emit(x+points[i-2],z+points[i-1],x+points[i],z+points[i+1],color);
    }
}
