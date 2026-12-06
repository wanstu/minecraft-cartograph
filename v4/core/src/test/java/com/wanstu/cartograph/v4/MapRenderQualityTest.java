package com.wanstu.cartograph.v4;
import java.nio.file.*;
import com.wanstu.cartograph.v4.MapRenderQuality.Preset;
public final class MapRenderQualityTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        var q=MapRenderQuality.defaults();
        int[][] expected={{125,100,75,50},{100,90,70,50},{90,80,60,35},{80,70,50,35}};
        for(var p:Preset.values())for(int l=0;l<11;l++){
            int group=l<=2?0:l<=5?1:l<=7?2:3;
            check(q.percent(p,l)==expected[group][p.ordinal()],"prototype defaults");
            q=q.with(p,l,25+p.ordinal()*11+l);
        }
        check(q.values().size()==44,"all 44 values");
        for(var p:Preset.values())for(int l=0;l<11;l++)check(q.percent(p,l)==25+p.ordinal()*11+l,"independent cells");
        var reset=q.reset(Preset.HIGH);
        check(reset.percent(Preset.HIGH,0)==125&&reset.percent(Preset.BALANCED,0)==36,"single preset reset");
        try{q.with(Preset.LOW,10,201);throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expectedError){}
        var display=new MapDisplaySettings();display.quality(q.select(Preset.LOW));display.cameraAnimations(false);
        var prefs=MapPreferences.capture(MapRaster.Style.SATELLITE_MODERN,new MapLayers(),display);
        var file=Files.createTempDirectory("quality-test").resolve("prefs");
        try{
            prefs.write(file);var restored=MapPreferences.read(file);
            check(prefs.equals(restored),"V7 roundtrip");
            var d=new MapDisplaySettings();restored.apply(new MapLayers(),d);
            check(d.quality().equals(display.quality())&&!d.cameraAnimations(),"restore all settings");
            MapPreferences.defaults().write(file);check(MapPreferences.read(file).quality().equals(MapRenderQuality.defaults()),"legacy defaults");
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(file.getParent());}
        check(MapRenderQuality.target(1920,1080,50,16384).equals(new MapRenderQuality.Size(960,540)),"50 percent dimensions");
        check(MapRenderQuality.target(1920,1080,125,16384).equals(new MapRenderQuality.Size(2400,1350)),"supersampling");
        for(int w:new int[]{1,320,1920,3840,7680})for(int h:new int[]{1,180,1080,2160,4320})for(int p:new int[]{25,35,50,75,90,100,125,200}){
            var s=MapRenderQuality.target(w,h,p,4096);
            check(s.width()>=1&&s.height()>=1&&s.width()<=4096&&s.height()<=4096&&(long)s.width()*s.height()<=MapRenderQuality.MAX_PIXELS,"bounded framebuffer");
        }
        var camera=new MapCamera(-23,64,19,1,40,60);
        var original=new MapProjection(camera).plan(640,480,-64,320,64);
        for(var p:Preset.values())for(int l=0;l<11;l++)MapRenderQuality.target(640,480,q.percent(p,l),4096);
        check(original.equals(new MapProjection(camera).plan(640,480,-64,320,64)),"quality independent geographic plan");
        System.out.println("PASS: 44 prototype values, per-preset reset, V7 and legacy preferences, 200 target bounds and unchanged geographic plan");
    }
}
