package com.wanstu.cartograph.v4;
public final class MapBookInkTest{
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var old=new MapBookInk.State(2,new long[0]);
  var a=MapBookInk.reveal(old,0,1,0b111);
  check(a.balance()==0&&a.pageMask(0)==3&&old.pageMask(0)==0,"bounded reveal and source intact");
  check(MapBookInk.reveal(a,0,1,-1L)==a,"no ink no new reveal");
  var b=MapBookInk.refill(a);
  check(b.balance()==5120&&b.pageMask(0)==3,"refill preserves drawing");
  var c=MapBookInk.reveal(b,0,1,7);
  check(c.balance()==5119&&c.pageMask(0)==7,"new chunk only");
  check(MapBookInk.reveal(c,0,1,7)==c,"no repeat debit");
  check(MapBookInk.reveal(c,1,1,-1L)==c,"unowned page");
  var d=MapBookInk.reveal(c,1,2,-1L);
  check(d.balance()==5055&&d.pageMask(1)==-1L&&d.drawnChunks()==67,"expanded page");
  d.inked()[0]=0;check(d.pageMask(0)==7,"defensive persistence mask");
  check(MapBookInk.reveal(d,1,2,0)==d,"no predicted terrain");
  var e=new MapBookInk.State(MapBookInk.MAX_TENTHS,new long[0]);check(MapBookInk.refill(e)==e,"overflow denied");
  for(int i=0;i<25;i++)d=MapBookInk.reveal(d,i,25,-1L);
  check(d.drawnChunks()==1600&&d.balance()==5120-1598,"all owned chunks exact debit");
  System.out.println("PASS: integer ink units, paid coverage, no repeat charge, refill, expansion, overflow, unknown mask, 1600 chunks");
 }
}
