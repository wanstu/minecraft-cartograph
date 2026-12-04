package com.wanstu.cartograph.v4;
import java.util.*;

/** Screen-space draft handles and edges share the same world-space projection as the outline. */
public final class RegionDraftHit {
    private RegionDraftHit(){}
    public static int vertex(List<RegionPolygon.Point> points,MapCamera camera,double x,double y,double radius){
        int best=-1;double distance=radius*radius;
        for(int i=0;i<points.size();i++){
            var p=points.get(i);var s=camera.project(new MapCamera.World(p.x(),camera.y(),p.z()));
            double d=square(s.x()-x)+square(s.y()-y);
            if(d<=distance&&(best<0||d<distance)){distance=d;best=i;}
        }
        return best;
    }
    /** Returns insertion index after the nearest edge, including the closing edge. */
    public static int edge(List<RegionPolygon.Point> points,MapCamera camera,double x,double y,double radius){
        if(points.size()<3)return -1;
        int best=-1;double distance=radius*radius;
        for(int i=0;i<points.size();i++){
            var a=points.get(i);var b=points.get((i+1)%points.size());
            var u=camera.project(new MapCamera.World(a.x(),camera.y(),a.z()));
            var v=camera.project(new MapCamera.World(b.x(),camera.y(),b.z()));
            double dx=v.x()-u.x(),dy=v.y()-u.y(),length=dx*dx+dy*dy;
            if(length<=0)continue;
            double t=Math.max(0,Math.min(1,((x-u.x())*dx+(y-u.y())*dy)/length));
            double d=square(x-u.x()-t*dx)+square(y-u.y()-t*dy);
            if(d<=distance&&(best<0||d<distance)){distance=d;best=i+1;}
        }
        return best;
    }
    private static double square(double x){return x*x;}
}
