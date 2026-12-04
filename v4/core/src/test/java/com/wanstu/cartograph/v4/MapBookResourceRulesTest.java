package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapBookResourceRulesTest {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var zero=new MapBookInk.State(0,new long[0]);
  for(int input=1;input<=100;input++)for(int cost=1;cost<=100;cost++){
   var r=new MapBookResourceRules(128,input,cost,false);
   var filled=MapBookInk.refill(zero,r,false);check(filled.balance()==128*input,"input");
   var paid=MapBookInk.reveal(filled,0,1,-1L,r,true);
   int count=Math.min(64,filled.balance()/cost);
   check(paid.drawnChunks()==count&&paid.balance()==filled.balance()-count*cost,"exact debit");
  }
  var perm=new MapBookResourceRules(128,40,1,true);
  check(MapBookInk.reveal(zero,0,1,-1L,perm,false)==zero,"first input required");
  var filled=MapBookInk.refill(zero,perm,false);
  check(MapBookInk.refill(filled,perm,true)==filled,"no extra permanent material");
  var all=MapBookInk.reveal(zero,0,1,-1L,perm,true);
  check(all.balance()==0&&all.drawnChunks()==64,"permanent after spent");
  var gray=MapBookPigment.color(zero,all,1,perm,false);check(gray==zero,"independent color unlock");
  var color=MapBookPigment.color(zero,all,1,perm,true);check(color.drawnChunks()==64,"permanent color");
  var g=new MapBookGlow.State(0,Set.of());var id=UUID.randomUUID();
  check(MapBookGlow.upgrade(g,id,true,perm,false)==g,"independent glow unlock");
  check(MapBookGlow.upgrade(g,id,false,perm,true)==g,"permanent respects survey");
  var upgraded=MapBookGlow.upgrade(g,id,true,perm,true);check(upgraded.balance()==0&&upgraded.markers().contains(id),"permanent glow");
  check(MapBookGlow.upgrade(upgraded,id,true,perm,true)==upgraded,"no duplicate");
  for(int bad:new int[]{0,-1,101}){try{new MapBookResourceRules(128,bad,1,false);throw new AssertionError("bad input");}catch(IllegalArgumentException expected){}try{new MapBookResourceRules(128,1,bad,false);throw new AssertionError("bad cost");}catch(IllegalArgumentException expected){}}
  System.out.println("PASS: 10000 multiplier combinations, separate unlocks, permanent and finite debit");
 }
}
