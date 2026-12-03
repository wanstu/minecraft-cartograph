package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.MapSymbolVisibility.*;
public final class MapSymbolVisibilityTest{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var cache=new MapSymbolVisibility();var cam=new MapCamera(0,64,0,2,35,45);
  var a=new Anchor(.5,64,.5);var b=new Anchor(3,70,8);var c=new Anchor(10,72,16);
  int[] calls={0};
  java.util.function.Function<Anchor,State> query=p->{calls[0]++;return p.equals(a)?State.OCCLUDED:p.equals(b)?State.VISIBLE:State.UNKNOWN;};
  cache.begin(cam,List.of("terrain1"));
  check(cache.state(a,query)==State.OCCLUDED&&cache.state(b,query)==State.VISIBLE&&cache.state(c,query)==State.UNKNOWN&&calls[0]==2,"budget");
  cache.begin(cam,List.of("terrain1"));check(cache.state(c,query)==State.UNKNOWN&&calls[0]==3,"deferred check");
  for(int i=0;i<1000;i++){cache.begin(cam,List.of("terrain1"));cache.state(a,query);cache.state(b,query);cache.state(c,query);}
  check(calls[0]==3,"stable cache");
  cache.begin(cam.withAngles(90,45),List.of("terrain1"));cache.state(a,query);check(calls[0]==4,"camera invalidation");
  cache.begin(cam.withAngles(90,45),List.of("terrain2"));cache.state(a,query);check(calls[0]==5,"terrain invalidation");
  check(markerColor(0x123456,State.VISIBLE)==0xff123456&&markerColor(0x123456,State.UNKNOWN)==0xff123456,"unknown not hidden");
  check(markerColor(0x123456,State.OCCLUDED)==0x99123456,"occluded remains visible");
  cache.clear();
  System.out.println("PASS: confirmed occlusion only dims symbols, unknown remains accessible, two checks/frame, stable cache/invalidation");
 }
}
