package com.wanstu.cartograph.v4;
public final class MapManagerPageTest {
    public static void main(String[] args){
        int cases=0;
        for(int total=0;total<=500;total++)for(int rows=1;rows<=8;rows++){
            int cursor=0;
            for(int request=0;;request++){
                var p=MapManagerPage.of(request,rows,total);
                if(p.from()!=cursor||p.to()<p.from()||p.to()-p.from()>rows||p.total()!=total||p.previous()!=(request>0))throw new AssertionError("page "+p);
                cursor=p.to();cases++;
                if(!p.next()){if(cursor!=total||MapManagerPage.of(Integer.MAX_VALUE,rows,total).page()!=p.page())throw new AssertionError("last");break;}
            }
            if(MapManagerPage.of(-1,rows,total).page()!=0)throw new AssertionError("first");
        }
        var max=MapManagerPage.of(Integer.MAX_VALUE,8,Integer.MAX_VALUE);
        if(max.to()!=Integer.MAX_VALUE||max.next())throw new AssertionError("overflow");
        System.out.println("PASS: "+cases+" pagination windows, empty, clamp and overflow");
    }
}
