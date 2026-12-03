package com.wanstu.cartograph.v4;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPolygon.Point;
public final class RegionDraftTest{
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args)throws Exception{
        var d=new RegionDraft();
        check(!d.undo(),"empty undo");
        check(d.add(new Point(0,0))==RegionDraft.Result.ADDED,"first point");
        check(d.add(new Point(0,0))==RegionDraft.Result.DUPLICATE&&d.size()==1,"duplicate rejection");
        d.add(new Point(10,0));d.add(new Point(10,10));d.add(new Point(0,10));
        check(d.finish().area()==100,"closed outline");
        check(d.undo()&&d.size()==3&&d.finish().area()==50,"undo last");
        var invalid=new RegionDraft();invalid.add(new Point(0,0));invalid.add(new Point(10,10));invalid.add(new Point(0,10));invalid.add(new Point(10,0));
        try{invalid.finish();throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expected){}
        check(invalid.size()==4&&invalid.undo(),"failed finish retains draft");
        var bounded=new RegionDraft();
        for(int i=0;i<RegionPolygon.MAX_VERTICES;i++)check(bounded.add(new Point(i,0))==RegionDraft.Result.ADDED,"add");
        check(bounded.add(new Point(129,0))==RegionDraft.Result.LIMIT,"vertex cap");
        var clip=RegionLineClip.clip(-100,40,200,40,100,80);
        check(clip!=null&&Math.abs(clip.x0())<1e-9&&Math.abs(clip.x1()-100)<1e-9,"viewport crossing");
        check(RegionLineClip.clip(-100,-100,-20,-20,100,80)==null,"outside");
        check(RegionLineClip.clip(40,-1e9,40,1e9,100,80)!=null,"world-scale vertical");
        check(RegionLineClip.clip(5,5,5,5,100,80)!=null,"zero length inside");
        var layers=new MapLayers();
        check(layers.visible(MapLayers.Layer.REGIONS)&&!layers.visible(MapLayers.Layer.REGION_BORDERS),"names only default");
        layers.toggle(MapLayers.Layer.REGION_BORDERS);layers.toggle(MapLayers.Layer.REGIONS);
        check(!layers.visible(MapLayers.Layer.REGIONS)&&layers.visible(MapLayers.Layer.REGION_BORDERS),"independent");
        var path=Files.createTempDirectory("cv42-boundaries").resolve("prefs");
        try{
            var pref=MapPreferences.capture(MapRaster.Style.SATELLITE_MODERN,layers,new MapDisplaySettings());
            pref.write(path);var restored=new MapLayers();MapPreferences.read(path).apply(restored,new MapDisplaySettings());
            check(!restored.visible(MapLayers.Layer.REGIONS)&&restored.visible(MapLayers.Layer.REGION_BORDERS),"persist border separately");
        }finally{Files.deleteIfExists(path);Files.deleteIfExists(path.getParent());}
        System.out.println("PASS: draft add/undo/cap/invalid retention, viewport line clipping, default name-only, persistent independent border toggle");
    }
}
