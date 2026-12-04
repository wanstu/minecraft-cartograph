package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.RegionPolygon.Point;
public final class RegionDraftEditTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var rect=NamedRegion.between(UUID.randomUUID(),-10,-20,9,-1,"地区","",0xabcdef);
        var draft=RegionDraft.fromRegion(rect);
        var initial=draft.points();
        check(draft.finish().area()==rect.area()&&draft.finish().minX()==rect.minX()&&draft.finish().maxZ()==rect.maxZ()+1,"inclusive rectangle conversion");
        check(!draft.canUndo(),"initial boundary not undoable");
        check(draft.move(0,initial.get(0))==RegionDraft.Result.UNCHANGED&&!draft.canUndo(),"click without drag does not change");
        check(draft.move(0,initial.get(1))==RegionDraft.Result.DUPLICATE&&!draft.canUndo(),"duplicate move rejected");
        check(draft.move(0,new Point(-12,-20))==RegionDraft.Result.ADDED,"move");
        check(draft.finish().area()>rect.area(),"moved geometry");
        check(draft.insert(1,new Point(0,-22))==RegionDraft.Result.ADDED,"edge insertion");
        check(draft.remove(3),"remove");
        check(draft.undo()&&draft.size()==5&&draft.undo()&&draft.size()==4&&draft.undo()&&draft.points().equals(initial),"undo each distinct edit");
        check(rect.polygon()==null&&rect.area()==400,"persisted original untouched");
        check(draft.move(1,new Point(-15,-10))==RegionDraft.Result.ADDED,"temporarily invalid geometry editable");
        try{draft.finish();throw new AssertionError("self intersection accepted");}catch(IllegalArgumentException expected){}
        check(draft.undo()&&draft.finish().area()==400,"failed finish retains editable history");
        int cases=0;
        for(double yaw:new double[]{0,45,90,180,270,359})for(double scale:new double[]{.5,1,4,16}){
            var c=new MapCamera(0,64,0,scale,yaw,90);
            for(int i=0;i<initial.size();i++){
                var a=initial.get(i);var b=initial.get((i+1)%initial.size());
                var v=c.project(new MapCamera.World(a.x(),64,a.z()));
                check(RegionDraftHit.vertex(initial,c,v.x(),v.y(),4)==i,"vertex hit");
                var e=c.project(new MapCamera.World((a.x()+b.x())/2.,64,(a.z()+b.z())/2.));
                check(RegionDraftHit.edge(initial,c,e.x(),e.y(),2)==i+1,"edge insertion including closing edge");
                check(RegionDraftHit.vertex(initial,c,10000,10000,4)==-1,"far vertex miss");
                cases++;
            }
        }
        for(int w:new int[]{320,450,640,1280})for(int h:new int[]{180,270,540,720}){
            var hud=MapHudLayout.floating(new MapDisplaySettings.Ui(1,w,h),false,false);
            var controls=RegionDraftControls.layout(w,h,hud,true);
            check(controls.size()==4,"four draft actions");
            for(var button:controls){var r=button.bounds();check(!hud.blocks(r.x()+r.w()/2.,r.y()+r.h()/2.),"draft control outside HUD");check(RegionDraftControls.at(controls,r.x()+r.w()/2.,r.y()+r.h()/2.)==button.action(),"draft hit");}
        }
        System.out.println("PASS: seeded polygon edits, undo, invalid finish retention, "+cases+" rotated/zoomed hit cases, 16 draft control layouts");
    }
}
