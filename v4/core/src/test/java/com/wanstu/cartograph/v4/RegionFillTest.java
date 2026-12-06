package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.RegionPolygon.Point;
public final class RegionFillTest{
    static Point p(int x,int z){return new Point(x,z);}
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static void verify(List<Point> points){
        var polygon=new RegionPolygon(points);long total=0;
        for(var t:RegionFill.triangles(polygon)){
            var a=t.a();var b=t.b();var c=t.c();
            long area=(long)(b.x()-a.x())*(c.z()-a.z())-(long)(b.z()-a.z())*(c.x()-a.x());
            check(area>0,"positive triangle");total+=area;
            check(polygon.contains((a.x()+(double)b.x()+c.x())/3,(a.z()+(double)b.z()+c.z())/3),"centroid inside");
        }
        check(total==polygon.twiceArea(),"exact area");
    }
    public static void main(String[] args){
        var shapes=List.of(List.of(p(0,0),p(10,0),p(10,10),p(0,10)),List.of(p(0,0),p(10,0),p(10,3),p(3,3),p(3,10),p(0,10)),List.of(p(0,0),p(5,0),p(10,0),p(10,10),p(0,10)),List.of(p(-30000000,-30000000),p(30000000,-30000000),p(30000000,30000000),p(-30000000,30000000)));
        int count=0;
        for(var shape:shapes){var points=new ArrayList<>(shape);for(int i=0;i<shape.size();i++){verify(points);Collections.reverse(points);verify(points);Collections.reverse(points);Collections.rotate(points,1);count+=2;}}
        System.out.println("PASS: "+count+" exact region triangulations, concave/collinear/reversed/world-limit geometry");
    }
}
