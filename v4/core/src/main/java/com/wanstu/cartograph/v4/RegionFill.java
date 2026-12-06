package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.RegionPolygon.Point;

/** Exact bounded triangulation of a validated simple polygon, preserving concavities. */
public final class RegionFill {
    private RegionFill(){}
    public record Triangle(Point a,Point b,Point c){}
    public static List<Triangle> triangles(RegionPolygon polygon){
        var points=new ArrayList<>(polygon.points());long signed=0;
        for(int i=0;i<points.size();i++){var a=points.get(i);var b=points.get((i+1)%points.size());signed+=(long)a.x()*b.z()-(long)b.x()*a.z();}
        if(signed<0)Collections.reverse(points);
        var result=new ArrayList<Triangle>(points.size()-2);
        while(points.size()>3){
            boolean found=false;int n=points.size();
            for(int i=0;i<n;i++){
                var a=points.get((i+n-1)%n);var b=points.get(i);var c=points.get((i+1)%n);
                long turn=cross(a,b,c);
                if(turn==0){points.remove(i);found=true;break;}
                if(turn<0)continue;
                boolean occupied=false;
                for(int j=0;j<n;j++){
                    if(j==i||j==(i+n-1)%n||j==(i+1)%n)continue;
                    var p=points.get(j);
                    if(cross(a,b,p)>=0&&cross(b,c,p)>=0&&cross(c,a,p)>=0){occupied=true;break;}
                }
                if(!occupied){result.add(new Triangle(a,b,c));points.remove(i);found=true;break;}
            }
            if(!found)throw new IllegalStateException("Cannot triangulate simple region");
        }
        if(cross(points.get(0),points.get(1),points.get(2))>0)result.add(new Triangle(points.get(0),points.get(1),points.get(2)));
        return List.copyOf(result);
    }
    private static long cross(Point a,Point b,Point c){
        return (long)(b.x()-a.x())*(c.z()-a.z())-(long)(b.z()-a.z())*(c.x()-a.x());
    }
}
