package com.wanstu.cartograph.v4;
public final class MapBookMarkerClickTest {
 public static void main(String[] args){
  var b=MapBookPageLayout.bounds(-3,-4,0);
  for(int side:new int[]{32,96,128,300,512}){
   for(int x=0;x<128;x++)for(int z=0;z<128;z++){
    var hit=MapBookAnnotations.blockAt(b,17,23,side,17+(x+.5)*side/128.,23+(z+.5)*side/128.);
    if(hit.x()!=b.minX()+x||hit.z()!=b.minZ()+z)throw new AssertionError("world coordinate");
    long mask=1L<<(z/16*8+x/16);
    if(!MapBookGlow.surveyed(b,mask,hit.x(),hit.z())||MapBookGlow.surveyed(b,~mask,hit.x(),hit.z()))throw new AssertionError("survey authorization");
   }
   if(MapBookAnnotations.blockAt(b,17,23,side,17+side,23)!=null||MapBookAnnotations.blockAt(b,17,23,side,16,23)!=null)throw new AssertionError("outside");
  }
  System.out.println("PASS: 81920 page click coordinate and paid mask checks");
 }
}
