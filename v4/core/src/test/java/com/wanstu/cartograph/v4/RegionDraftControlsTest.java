package com.wanstu.cartograph.v4;
public final class RegionDraftControlsTest {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        int shown=0,fallback=0;
        for(int w:new int[]{1,100,190,320,450,640,1280})for(int h:new int[]{1,80,100,180,270,720})for(boolean debug:new boolean[]{false,true}){
            var hud=new MapHudLayout(w,h,debug);
            var buttons=RegionDraftControls.layout(w,h,hud);
            if(buttons.isEmpty()){fallback++;continue;}
            shown++;
            check(buttons.size()==3,"three actions");
            for(var b:buttons){
                var r=b.bounds();
                check(r.x()>=0&&r.y()>=0&&r.x()+r.w()<=w&&r.y()+r.h()<=h,"within screen");
                check(!r.intersects(hud.header())&&!r.intersects(hud.status())&&!r.intersects(hud.debug()),"HUD disjoint");
                check(hud.controls().stream().noneMatch(c->c.bounds().intersects(r)),"toolbar disjoint");
                check(RegionDraftControls.at(buttons,r.x()+r.w()/2.,r.y()+r.h()/2.)==b.action(),"hit test");
            }
        }
        check(RegionDraftControls.layout(450,270,new MapHudLayout(450,270,false)).size()==3,"normal viewport");
        System.out.println("PASS: "+shown+" visible layouts, "+fallback+" keyboard fallback layouts");
    }
}
