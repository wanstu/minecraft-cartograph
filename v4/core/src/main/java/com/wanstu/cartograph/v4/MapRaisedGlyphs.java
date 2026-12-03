package com.wanstu.cartograph.v4;

import java.util.Arrays;

/** Drape the existing cartographic feature strokes on the observed surface.
 * The underlying relief already contains measured canopy/constructed heights.
 * No invented tree trunks, roofs, or heights. Unknown cells interrupt strokes. */
public final class MapRaisedGlyphs {
    private MapRaisedGlyphs(){}
    public static final int MAX_SYMBOLS=128, MAX_SEGMENTS_PER_SYMBOL=100;
    @FunctionalInterface public interface Line{
        void emit(double x0,double z0,double x1,double z1,float y,int color);
    }
    public static int emit(MapRaster raster,MapLandforms.Symbol symbol,MapRaster.Style style,Line sink){
        int[] count={0};
        MapLandformGlyphs.emit(symbol,style,(x0,z0,x1,z1,color)->{
            double dx=x1-x0,dz=z1-z0;
            // All source glyphs fit their 8x8 cell footprint. Split at each
            // intersected grid line, so no line bridges distinct heights.
            double[] cuts=new double[20];int n=0;cuts[n++]=0;cuts[n++]=1;
            if(dx!=0)for(int i=(int)Math.floor(Math.min(x0,x1))+1;i<Math.max(x0,x1);i++)cuts[n++]=(i-x0)/dx;
            if(dz!=0)for(int i=(int)Math.floor(Math.min(z0,z1))+1;i<Math.max(z0,z1);i++)cuts[n++]=(i-z0)/dz;
            Arrays.sort(cuts,0,n);
            double start=0;
            for(int i=1;i<n;i++){
                double end=cuts[i];
                if(end-start<1e-9)continue;
                double mid=(start+end)*.5;
                int x=(int)Math.floor(x0+mid*dx),z=(int)Math.floor(z0+mid*dz);
                if(x>=0&&x<32&&z>=0&&z<32){
                    int slot=z*32+x;float y=raster.surface(slot);
                    if(count[0]<MAX_SEGMENTS_PER_SYMBOL&&raster.completeSurface(slot)&&Float.isFinite(y)){
                        sink.emit(x0+start*dx,z0+start*dz,x0+end*dx,z0+end*dz,y,color);
                        count[0]++;
                    }
                }
                start=end;
            }
        });
        return count[0];
    }
}
