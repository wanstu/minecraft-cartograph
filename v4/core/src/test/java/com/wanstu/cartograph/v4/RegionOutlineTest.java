package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPolygon.Point;
public final class RegionOutlineTest{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var points=new ArrayList<Point>();
  for(int i=0;i<128;i++){double a=i*Math.PI*2/128;points.add(new Point((int)Math.round(400*Math.cos(a)),(int)Math.round(400*Math.sin(a))));}
  var polygon=new RegionPolygon(points);
  var original=polygon.points();
  for(double scale:new double[]{.003,.03,.21,1,4,16}){
   var reduced=RegionOutline.simplify(original,scale);
   check(reduced.size()>=3&&reduced.size()<=original.size(),"bounded count");
   for(var p:original){
    double min=Double.POSITIVE_INFINITY;
    for(int i=0;i<reduced.size();i++)min=Math.min(min,RegionOutline.distanceSquared(p,reduced.get(i),reduced.get((i+1)%reduced.size())));
    check(Math.sqrt(min)*scale<=RegionOutline.TOLERANCE_PIXELS+1e-8,"screen tolerance");
   }
   System.out.println("scale="+scale+" original="+original.size()+" render="+reduced.size());
  }
  check(original.size()==128&&polygon.points().equals(points),"stored geometry unchanged");
  var triangle=List.of(new Point(0,0),new Point(10,0),new Point(0,10));
  check(RegionOutline.simplify(triangle,.003).equals(triangle),"triangle retained");
  System.out.println("PASS: bounded visual approximation, original geometry untouched");
 }
}
