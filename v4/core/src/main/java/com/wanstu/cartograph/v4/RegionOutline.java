package com.wanstu.cartograph.v4;
import java.util.*;

/** Render-only screen-space simplification. Stored boundaries and hit testing remain exact. */
public final class RegionOutline {
    public static final double TOLERANCE_PIXELS=.75;
    private RegionOutline(){}
    public static List<RegionPolygon.Point> simplify(List<RegionPolygon.Point> points,double pixelsPerBlock){
        int n=points.size();
        if(n<=3||!Double.isFinite(pixelsPerBlock)||pixelsPerBlock<=0)return points;
        double tolerance=TOLERANCE_PIXELS/pixelsPerBlock;
        double tolerance2=tolerance*tolerance;
        var a=points.getFirst();
        int split=1;double far=-1;
        for(int i=1;i<n;i++){
            var b=points.get(i);double dx=(double)b.x()-a.x(),dz=(double)b.z()-a.z(),distance=dx*dx+dz*dz;
            if(distance>far){far=distance;split=i;}
        }
        boolean[] keep=new boolean[n+1];keep[0]=keep[split]=keep[n]=true;
        simplifyArc(points,0,split,tolerance2,keep);
        simplifyArc(points,split,n,tolerance2,keep);
        var out=new ArrayList<RegionPolygon.Point>(n);
        for(int i=0;i<n;i++)if(keep[i])out.add(points.get(i));
        // Never collapse small or narrow regions into a line or an empty outline.
        return out.size()<3?points:List.copyOf(out);
    }
    private static void simplifyArc(List<RegionPolygon.Point> points,int from,int to,double tolerance2,boolean[] keep){
        if(to-from<=1)return;
        var a=points.get(from);var b=points.get(to%points.size());
        int far=-1;double max=tolerance2;
        for(int i=from+1;i<to;i++){
            double d=distanceSquared(points.get(i),a,b);
            if(d>max){max=d;far=i;}
        }
        if(far>=0){keep[far]=true;simplifyArc(points,from,far,tolerance2,keep);simplifyArc(points,far,to,tolerance2,keep);}
    }
    static double distanceSquared(RegionPolygon.Point p,RegionPolygon.Point a,RegionPolygon.Point b){
        double dx=(double)b.x()-a.x(),dz=(double)b.z()-a.z(),x=(double)p.x()-a.x(),z=(double)p.z()-a.z();
        double length=dx*dx+dz*dz;
        double t=length==0?0:Math.max(0,Math.min(1,(x*dx+z*dz)/length));
        double ex=x-t*dx,ez=z-t*dz;return ex*ex+ez*ez;
    }
}
