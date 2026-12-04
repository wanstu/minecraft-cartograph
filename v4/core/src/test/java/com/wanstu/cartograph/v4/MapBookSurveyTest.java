package com.wanstu.cartograph.v4;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
public final class MapBookSurveyTest{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.OTHER);
  var entry=Entry.leaf(feature,64,64,0,10000,10000,10000);
  var data=new HashMap<Integer,Entry>();for(int i=0;i<1024;i++)data.put(i,entry);
  long all=0;
  for(int i=0;i<16;i++){
    var tile=new Page(new Key(0,-2,3),1,data);
    long mask=MapBookInk.observedChunks(tile,i);
    check(mask==MapBookInk.tileMask(i)&&Long.bitCount(mask)==4&&(all&mask)==0,"tile layout");
    all|=mask;
  }
  check(all==-1L,"full page");
  data.remove(0);var tile=new Page(new Key(0,-2,3),2,data);
  check(MapBookInk.observedChunks(tile,0)==0x302L,"incomplete chunk not paid");
  var state=MapBookInk.reveal(new MapBookInk.State(2,new long[25]),0,1,MapBookInk.observedChunks(tile,0));
  check(state.balance()==0&&state.drawnChunks()==2&&(state.pageMask(0)&1)==0,"exactly two paid, no partial chunk");
  check(MapBookInk.reveal(state,0,1,-1)==state,"no ink no reveal");
  System.out.println("PASS: authoritative complete-chunk mask, 16 nonoverlapping tiles, partial unknown skipped, exact debit");
 }
}
