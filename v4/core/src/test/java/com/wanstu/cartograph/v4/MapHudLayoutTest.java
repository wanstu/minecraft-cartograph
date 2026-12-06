package com.wanstu.cartograph.v4;

import static com.wanstu.cartograph.v4.MapHudLayout.*;

public final class MapHudLayoutTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        int cases=0;
        for(int width:new int[]{1,32,80,120,160,240,320,426,640,854,1280,1920})
            for(int height:new int[]{1,24,60,100,120,180,240,360,480,720,1080})
                for(boolean debug:new boolean[]{false,true}){
                    var layout=new MapHudLayout(width,height,debug);
                    for(var c:layout.controls()){
                        var r=c.bounds();
                        check(r.x()>=0&&r.y()>=0&&r.x()+r.w()<=width&&r.y()+r.h()<=height,"control within viewport");
                        check(layout.actionAt(r.x()+r.w()/2.,r.y()+r.h()/2.)==c.action(),"same draw and hit region");
                        check(layout.blocks(r.x(),r.y()),"UI blocks map input");
                        check(!layout.permitsLabel(r.x()+r.w()/2,r.y()+r.h()/2,0,0),"label excluded");
                        for(var other:layout.controls())if(c!=other)check(!r.intersects(other.bounds()),"control overlap");
                        if(c.action()!=Action.CLOSE){
                            check(!r.intersects(layout.header())&&!r.intersects(layout.status()),"toolbar outside bars");
                            if(layout.debug().w()>0)check(!r.intersects(layout.debug()),"toolbar outside diagnostics");
                        }
                    }
                    for(var dock:layout.docks()){
                        var r=dock.bounds();
                        check(r.x()>=0&&r.y()>=0&&r.x()+r.w()<=width&&r.y()+r.h()<=height,"dock within viewport");
                        check(layout.blocks(r.x(),r.y()),"dock padding blocks map drag");
                        check(!layout.permitsLabel(r.x(),r.y(),0,0),"dock padding excludes labels");
                        check(!r.intersects(layout.header())&&!r.intersects(layout.status()),"dock outside bars");
                        if(layout.debug().w()>0)check(!r.intersects(layout.debug()),"dock outside diagnostics");
                        for(var other:layout.docks())if(dock!=other)check(!r.intersects(other.bounds()),"dock overlap");
                        for(var child:dock.controls())check(r.contains(child.bounds().x(),child.bounds().y())&&r.contains(child.bounds().x()+child.bounds().w()-1,child.bounds().y()+child.bounds().h()-1),"control within dock");
                    }
                    cases++;
                }
        var hud=new MapHudLayout(640,360,false);
        check(!hud.blocks(320,180)&&hud.permitsLabel(320,180,30,8),"unblocked central map");
        check(!hud.permitsLabel(320,34,30,5),"label bounds intersect header");
        check(!hud.permitsLabel(0,180,10,5),"label offscreen");
        check(hud.docks().size()==4,"four semantic dock groups");
        check(hud.controls().size()==11,"normal size all controls");
        var gesture=new Gesture();
        gesture.press(false,0);check(!gesture.canPan(0),"toolbar-start drag blocked even outside");
        gesture.release(0);gesture.press(true,0);check(gesture.canPan(0)&&!gesture.canPan(1),"map-only left drag");
        gesture.release(1);check(gesture.canPan(0),"unrelated release");
        gesture.release(0);check(!gesture.canPan(0),"release");
        gesture.press(true,0);gesture.cancel();check(!gesture.canPan(0),"popup/resize cancels");
        for(int w:new int[]{240,320,426,640,854,1280,1920})for(int h:new int[]{180,240,360,480,720,1080})for(boolean open:new boolean[]{false,true}){
            var l=MapHudLayout.floating(new MapDisplaySettings.Ui(1,w,h),true,open);
            check(l.controls().size()==(open?12:3),"V5 menu exposes all actions on supported sizes");
            check(!l.header().intersects(l.status()),"V5 chrome disjoint");
            for(var c:l.controls()){
                var r=c.bounds();
                check(r.x()>=0&&r.y()>=0&&r.x()+r.w()<=w&&r.y()+r.h()<=h,"V5 control fits");
                check(l.actionAt(r.x()+r.w()/2.,r.y()+r.h()/2.)==c.action(),"V5 shared hit bounds");
                check(l.blocks(r.x(),r.y())&&!l.permitsLabel(r.x(),r.y(),0,0),"V5 UI excludes map input/labels");
                check(!r.intersects(l.header())&&!r.intersects(l.status()),"V5 chrome nonoverlap");
                for(var other:l.controls())if(c!=other)check(!r.intersects(other.bounds()),"V5 controls disjoint");
            }
        }
        var v5=MapHudLayout.floating(new MapDisplaySettings.Ui(1,320,180),false,false);
        check(!v5.blocks(160,90),"V5 center unobstructed");
        check(RegionDraftControls.layout(320,180,v5).size()==3,"V5 draft buttons remain visible");
        var orbit=new MapOrbitGesture(0);
        var camera=new MapCamera(0,64,0,1,0,90);
        orbit.press(true,2,new MapCamera.World(0,64,0));
        check(!orbit.active(),"V5 middle button unused");
        orbit.press(true,0,new MapCamera.World(0,64,0));
        check(orbit.active()&&!orbit.drag(camera,0,20,20).equals(camera),"V5 left orbit");
        orbit.release(0);check(!orbit.active(),"V5 release clears orbit");
        System.out.println("PASS: "+cases+" HUD size/diagnostic combinations, shared hit/label exclusion and gesture ownership");
    }
}
