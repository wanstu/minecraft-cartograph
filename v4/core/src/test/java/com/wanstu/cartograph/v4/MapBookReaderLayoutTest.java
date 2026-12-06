package com.wanstu.cartograph.v4;
import java.util.List;
public final class MapBookReaderLayoutTest {
    public static void main(String[] args){
        int cases=0;
        for(int w=80;w<=1000;w+=10)for(int h=100;h<=700;h+=10)for(boolean owner:new boolean[]{false,true}){
            var l=MapBookReaderLayout.of(w,h,owner);
            var rects=List.of(l.page(),l.resources(),l.previous(),l.next(),l.settings(),l.progress(),l.index(w,h),l.close(w,h));
            for(var a:rects)if(a.w()>0&&a.h()>0){
                if(a.x()<0||a.y()<0||a.x()+a.w()>w||a.y()+a.h()>h)throw new AssertionError("outside "+w+"x"+h+" "+a);
                for(var b:rects)if(a!=b&&b.w()>0&&b.h()>0&&a.intersects(b))throw new AssertionError("overlap "+w+"x"+h+" "+a+" "+b);
            }
            if(w>=100&&h>=160&&l.resources().w()==0)throw new AssertionError("missing balances "+w+"x"+h);
            if(!owner&&l.settings().w()!=0)throw new AssertionError("permissions");
            if(l.page().w()!=l.page().h())throw new AssertionError("square");
            cases++;
        }
        System.out.println("PASS: "+cases+" atlas responsive layout combinations");
    }
}
