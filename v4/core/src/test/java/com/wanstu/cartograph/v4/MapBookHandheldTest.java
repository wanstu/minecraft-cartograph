package com.wanstu.cartograph.v4;
public final class MapBookHandheldTest{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  int n=0;
  for(int ox:new int[]{-234375,-2,0,1,234370})for(int oz:new int[]{-234375,-3,0,234370})
   for(int i=0;i<MapBookPageLayout.MAX_PAGES;i++){
    var b=MapBookPageLayout.bounds(ox,oz,i);
    double x=b.minX()+.5,z=b.minZ()+.5;
    check(MapBookPageLayout.pageAt(ox,oz,i+1,x,z)==i,"owned page");
    check(MapBookPageLayout.pageAt(ox,oz,i+1,b.maxX()+.999,b.maxZ()+.999)==i,"fractional edge");
    if(i>0)check(MapBookPageLayout.pageAt(ox,oz,i,x,z)==-1,"unowned page");
    n++;
   }
  check(MapBookPageLayout.pageAt(0,0,25,Double.NaN,0)==-1,"invalid position");
  System.out.println("PASS: "+n+" held page cases, negative positions, owned coverage only");
 }
}
