package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapBookGlowTest {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var a=UUID.randomUUID();var b=UUID.randomUUID();
  var empty=new MapBookGlow.State(0,Set.of());
  check(MapBookGlow.upgrade(empty,a,true)==empty,"no ink");
  var full=MapBookGlow.refill(empty);check(full.balance()==1280,"refill");
  check(MapBookGlow.upgrade(full,a,false)==full,"unpaid terrain");
  var first=MapBookGlow.upgrade(full,a,true);check(first.balance()==1270&&first.markers().contains(a),"first debit");
  check(MapBookGlow.upgrade(first,a,true)==first,"identity no repeat debit");
  var second=MapBookGlow.upgrade(first,b,true);check(second.balance()==1260&&second.markers().size()==2,"separate marker");
  check(MapBookGlow.refill(second).markers().equals(second.markers()),"refill retains markers");
  var bounds=MapBookPageLayout.bounds(-1,-2,0);
  for(int z=0;z<128;z++)for(int x=0;x<128;x++){
   int bit=z/16*8+x/16;
   check(MapBookGlow.surveyed(bounds,1L<<bit,(int)bounds.minX()+x,(int)bounds.minZ()+z),"negative world alignment");
  }
  check(!MapBookGlow.surveyed(bounds,-1L,(int)bounds.maxX()+1,(int)bounds.minZ()),"outside page");
  System.out.println("PASS: glow balance, marker ID idempotency, surveyed-only and 16384 negative-coordinate cases");
 }
}
