package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapBookIndexLayoutTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        int cases=0;
        for(int w:new int[]{100,160,240,320,450,640,1280})for(int h:new int[]{100,120,180,270,540,720})for(int count=1;count<=25;count++){
            var cells=MapBookIndexLayout.of(w,h,count);
            if(cells.isEmpty()){check(h<112,"only too-small view may omit index");continue;}
            check(cells.size()==25&&cells.stream().filter(MapBookIndexLayout.Cell::unlocked).count()==count,"purchased pages");
            var origin=cells.getFirst().bounds();int pitch=origin.w()+2;
            for(var cell:cells){
                var r=cell.bounds();var o=MapBookPageLayout.offset(cell.page());
                check(r.x()==origin.x()+o.x()*pitch&&r.y()==origin.y()+o.z()*pitch,"geographic ordering");
                check(r.x()>=0&&r.x()+r.w()<=w&&r.y()>=31&&r.y()+r.h()<=h-25,"in bounds / clear footer");
                for(var other:cells)if(other!=cell)check(!r.intersects(other.bounds()),"unique cells");
            }
            cases++;
        }
        System.out.println("PASS: "+cases+" geographic index layouts, ownership gates, footer clearance and page ordering");
    }
}
