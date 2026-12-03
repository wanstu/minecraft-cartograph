package com.wanstu.cartograph.v4;
import java.util.*;
public final class RegionDrapeTest{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void close(double a,double b){check(Math.abs(a-b)<1e-7,a+" != "+b);}
 static NamedRegion rect(int a,int b,int c,int d){return NamedRegion.between(new UUID(0,1),a,b,c,d,"test","",0xffbb55);}
 public static void main(String[] args){
  var r=rect(-2,-2,1,1);
  var bounds=new MapProjection.Bounds(-10,-10,10,10);
  var a=RegionDrape.plan(List.of(r),bounds,0,2048,(x,z)->new SurfaceAnchor.Sample(64+x,0));
  check(a.visited()==16&&a.segments().size()==10&&!a.limited(),"rectangle exact cells");
  for(var s:a.segments()){
   check(Math.hypot(s.x1()-s.x0(),s.z1()-s.z0())>=1,"nonempty segment");
   check(s.y()==64+Math.floor((s.x0()+s.x1())/2),"measured height");
  }
  check(a.joins().size()==6,"observed height transitions");
  for(var join:a.joins())check(Math.abs(join.y1()-join.y0())==1,"join only consecutive observed heights");
  var stepped=RegionDrape.plan(List.of(r),bounds,0,2048,(x,z)->x==0?null:new SurfaceAnchor.Sample(64+x,0));
  check(stepped.joins().size()==2,"no join across unknown");
  var holes=RegionDrape.plan(List.of(r),bounds,0,2048,(x,z)->x==0?null:new SurfaceAnchor.Sample(80,0));
  check(holes.visited()==16&&holes.segments().size()==6,"unknown holes");
  check(holes.segments().stream().noneMatch(s->Math.floor((s.x0()+s.x1())/2)==0),"no fabricated bridge");
  var diag=NamedRegion.polygon(new UUID(0,2),List.of(new RegionPolygon.Point(-4,-4),new RegionPolygon.Point(4,4),new RegionPolygon.Point(4,-4)),"poly","",0xffcc55);
  var coarse=RegionDrape.plan(List.of(diag),bounds,1,2048,(x,z)->new SurfaceAnchor.Sample(75,2));
  check(coarse.visited()==12&&coarse.segments().size()==3,"coarse diagonal traverses cells");
  check(RegionDrape.plan(List.of(diag),bounds,1,2048,(x,z)->new SurfaceAnchor.Sample(75,0)).segments().isEmpty(),"finer children conservatively skipped");
  var big=rect(-29999999,0,29999998,100);
  var clipped=RegionDrape.plan(List.of(big),bounds,0,2048,(x,z)->new SurfaceAnchor.Sample(60,0));
  check(clipped.visited()==20&&clipped.segments().size()==1,"world scale edge clipped before sampling");
  var limited=RegionDrape.plan(List.of(big),bounds,0,5,(x,z)->null);
  check(limited.visited()==5&&limited.limited()&&limited.segments().isEmpty(),"missing samples count against budget");
  var missed=RegionDrape.plan(List.of(r),new MapProjection.Bounds(50,50,80,80),0,2048,(x,z)->{throw new AssertionError("outside sampled");});
  check(missed.visited()==0,"offscreen cull");
  System.out.println("PASS: cell-exact heights, unknown holes, diagonal/negative coordinates, LOD fallback, clipped world scale and bounded missing work");
 }
}
