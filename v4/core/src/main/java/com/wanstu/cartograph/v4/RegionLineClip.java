package com.wanstu.cartograph.v4;

/** Bounded Liang-Barsky viewport clip for region outlines. */
public final class RegionLineClip {
    private RegionLineClip(){}
    public record Segment(double x0,double y0,double x1,double y1){}
    public static Segment clip(double x0,double y0,double x1,double y1,double width,double height){
        if(!Double.isFinite(x0)||!Double.isFinite(y0)||!Double.isFinite(x1)||!Double.isFinite(y1)||width<=0||height<=0)return null;
        double dx=x1-x0,dy=y1-y0,t0=0,t1=1;
        double[] p={-dx,dx,-dy,dy},q={x0,width-x0,y0,height-y0};
        for(int i=0;i<4;i++){
            if(p[i]==0){if(q[i]<0)return null;continue;}
            double t=q[i]/p[i];
            if(p[i]<0)t0=Math.max(t0,t);else t1=Math.min(t1,t);
            if(t0>t1)return null;
        }
        return new Segment(x0+t0*dx,y0+t0*dy,x0+t1*dx,y0+t1*dy);
    }
}
