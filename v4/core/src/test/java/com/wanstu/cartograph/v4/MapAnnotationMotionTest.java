package com.wanstu.cartograph.v4;
import java.nio.file.*;
import com.wanstu.cartograph.v4.MapAnnotationMotion.Mode;
public final class MapAnnotationMotionTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        double last=1;
        for(int tilt=30;tilt<=90;tilt++){
            double value=MapAnnotationMotion.target(Mode.AUTO,tilt,false);
            check(value<=last&&value>=0,"monotone continuous tilt");
            last=value;
            check(MapAnnotationMotion.target(Mode.FLAT,tilt,false)==0,"flat");
            check(MapAnnotationMotion.target(Mode.SIMPLE,tilt,false)==0,"simple");
            check(MapAnnotationMotion.target(Mode.FLOATING,tilt,false)==1,"floating");
            for(var mode:Mode.values())check(MapAnnotationMotion.target(mode,tilt,true)==0,"draft overrides mode");
        }
        check(last==0&&MapAnnotationMotion.target(Mode.AUTO,60,false)==1,"tilt endpoints");
        var motion=new MapAnnotationMotion();long t=1_000_000_000L,d=MapAnnotationMotion.DURATION_NANOS;
        check(motion.update(Mode.AUTO,90,true,false,t)==0,"initial");
        check(motion.update(Mode.AUTO,60,true,false,t)==0,"transition start");
        check(Math.abs(motion.update(Mode.AUTO,60,true,false,t+d/2)-.5)<1e-9,"transition midpoint");
        check(motion.update(Mode.AUTO,60,true,false,t+d)==1,"transition end");
        check(motion.update(Mode.AUTO,90,true,false,t+d)==1,"reverse start");
        double middle=motion.update(Mode.AUTO,90,true,false,t+d+d/2);
        check(Math.abs(middle-.5)<1e-9,"reverse midpoint");
        check(motion.update(Mode.FLOATING,90,true,false,t+d+d/2)==middle,"interrupted transition continuity");
        check(motion.update(Mode.FLOATING,90,true,true,t+2*d)==0,"draft instant flat");
        check(motion.update(Mode.FLOATING,90,false,false,t+2*d)==1,"disabled instant");
        var file=Files.createTempDirectory("cartograph-motion").resolve("prefs");
        try{
            var display=new MapDisplaySettings();var layers=new MapLayers();
            for(var mode:Mode.values())for(boolean animations:new boolean[]{false,true}){
                display.annotationMode(mode);display.annotationAnimations(animations);
                var expected=MapPreferences.capture(MapRaster.Style.SATELLITE_MODERN,layers,display);
                expected.write(file);var actual=MapPreferences.read(file);
                check(expected.equals(actual),"preference round trip");
                var restored=new MapDisplaySettings();actual.apply(new MapLayers(),restored);
                check(restored.annotationMode()==mode&&restored.annotationAnimations()==animations,"apply");
            }
            display.reset();check(display.annotationMode()==Mode.AUTO&&display.annotationAnimations(),"defaults");
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(file.getParent());}
        System.out.println("PASS: continuous angle modes, 220ms interruption-safe animation, draft and instant override, settings persistence");
    }
}
