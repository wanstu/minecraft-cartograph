package com.wanstu.cartograph.v4;
public final class MapBookPigmentTest {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        var empty=new MapBookInk.State(0,new long[0]);
        var survey=MapBookInk.reveal(new MapBookInk.State(3,new long[0]),0,1,7);
        var pigment=new MapBookInk.State(2,new long[0]);
        check(MapBookPigment.color(pigment,empty,1)==pigment,"pigment before survey no debit");
        var partial=MapBookPigment.color(pigment,survey,1);
        check(partial.balance()==0&&partial.pageMask(0)==3,"limited pigment");
        check(MapBookPigment.color(partial,survey,1)==partial,"no repeat debit");
        var full=MapBookPigment.color(MapBookPigment.refill(partial),survey,1);
        check(full.balance()==5119&&full.pageMask(0)==7,"incremental refill");
        check(MapBookPigment.visibleColor(full,empty,0)==0,"blank wins");
        for(int bit=0;bit<64;bit++)for(int tile=0;tile<16;tile++){
            int bits=MapBookPigment.tileBits(1L<<bit,tile);
            for(int pixel=0;pixel<1024;pixel++){
                int chunk=(tile/4*2+pixel/512)*8+tile%4*2+(pixel%32)/16;
                check(MapBookPigment.coloredPixel(bits,pixel)==(chunk==bit),"world alignment");
            }
        }
        System.out.println("PASS: independent pigment ledger, refill, hidden priority, 1048576 pixel-to-mask cases");
    }
}
