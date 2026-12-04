package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapBookPageLayoutTest{
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  check(MapBookPageLayout.PAGE_BLOCKS==128&&MapBookPageLayout.CHUNKS_PER_PAGE==8,"128-block pages");
  check(MapBookPageLayout.order().size()==25&&new HashSet<>(MapBookPageLayout.order()).size()==25,"25 unique spiral pages");
  check(MapBookPageLayout.offset(0).equals(new MapBookPageLayout.Offset(0,0)),"first page at origin");
  check(MapBookPageLayout.offset(1).equals(new MapBookPageLayout.Offset(-1,0)),"prototype page order");
  int ox=-3,oz=4;
  var first=MapBookPageLayout.bounds(ox,oz,0);
  check(first.minX()==-384&&first.minZ()==512&&first.maxX()==-257&&first.maxZ()==639,"negative/positive page bounds");
  int count=0;
  for(int z=32;z<40;z++)for(int x=-24;x<-16;x++){
   check(MapBookPageLayout.coversChunk(ox,oz,1,x,z),"first page chunk");
   count++;
  }
  check(count==64,"one page covers exactly 64 chunks");
  check(!MapBookPageLayout.coversChunk(ox,oz,1,-25,0),"outside first page");
  check(MapBookPageLayout.coversChunk(ox,oz,2,-25,32),"second page left neighbor");
  check(MapBookPageLayout.pageIndexForChunk(ox,oz,2,-25,32)==1,"page index");
  check(MapBookPageLayout.pageIndexForChunk(ox,oz,0,-24,32)==0,"page count clamps to base page");
  check(MapBookPageLayout.pageIndexForChunk(ox,oz,99,-8,48)>=0,"page count clamps to max");
  check(MapBookPageLayout.originPageX(-.01)==-1&&MapBookPageLayout.originPageX(-128)==-1&&MapBookPageLayout.originPageX(-128.01)==-2,"negative floor alignment X");
  check(MapBookPageLayout.originPageZ(127.99)==0&&MapBookPageLayout.originPageZ(128)==1,"positive floor alignment Z");
  var allKeys=new HashSet<RegionPageStore.Key>();
  for(int i=0;i<MapBookPageLayout.MAX_PAGES;i++){
   var b=MapBookPageLayout.bounds(ox,oz,i);
   var keys=MapBookPageLayout.renderKeys(ox,oz,i);
   check(keys.size()==16,"page exact tile count");
   for(var k:keys){
    check(k.lod()==0&&k.x()*32L>=b.minX()&&k.x()*32L+31<=b.maxX()&&k.z()*32L>=b.minZ()&&k.z()*32L+31<=b.maxZ(),"no outside tile");
    check(allKeys.add(k),"no page overlap");
   }
  }
  check(allKeys.size()==400,"all page tile coverage");
  System.out.println("PASS: 25-page prototype spiral, 128x128 page bounds, 8x8 chunk coverage and negative-world alignment");
 }
}
