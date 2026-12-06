package com.wanstu.cartograph.v4;
import java.nio.file.*;
public final class MapCameraTransitionTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        long t=1000000000L,d=MapCameraTransition.DURATION_NANOS;
        int count=0;
        for(double yaw:new double[]{0,1,90,180,270,359})for(double endYaw:new double[]{0,1,90,180,270,359})for(double tilt:new double[]{30,45,60,90})for(double endTilt:new double[]{30,45,60,90}){
            var start=new MapCamera(-120,64,300,2,yaw,tilt);
            var pivot=new MapCamera.World(-108,80,311);
            var expected=start.orbitAt(endYaw,endTilt,pivot);
            var motion=new MapCameraTransition();
            var first=motion.begin(start,endYaw,endTilt,pivot,t,true);
            if(!motion.active()){check(first.equals(expected),"no-op");continue;}
            check(first.equals(start),"start");
            var before=start.project(pivot);
            for(int i=0;i<=10;i++){
                var frame=motion.sample(t+d*i/10);
                var actual=frame.project(pivot);
                check(Math.hypot(actual.x()-before.x(),actual.y()-before.y())<1e-8,"pivot invariant");
                if(i==10)check(frame.equals(expected)&&!motion.active(),"exact endpoint");
            }
            count++;
        }
        var c=new MapCamera(0,64,0,2,359,90);
        var pivot=new MapCamera.World(0,64,0);
        var a=new MapCameraTransition();a.begin(c,1,60,pivot,t,true);
        var mid=a.sample(t+d/2);check(Math.min(mid.yawDegrees(),360-mid.yawDegrees())<1e-8,"shortest arc");
        check(a.begin(mid,180,90,pivot,t+d/2,true).equals(mid),"interrupt continuity");
        a.cancel();check(!a.active(),"cancel");
        check(a.begin(c,1,60,pivot,t,false).equals(c.orbitAt(1,60,pivot))&&!a.active(),"instant");
        var path=Files.createTempDirectory("camera-motion").resolve("prefs");
        try{
            var display=new MapDisplaySettings();var layers=new MapLayers();
            display.cameraAnimations(false);display.annotationAnimations(true);
            var prefs=MapPreferences.capture(MapRaster.Style.SATELLITE_MODERN,layers,display);prefs.write(path);
            check(prefs.equals(MapPreferences.read(path)),"v6 round trip");
            var restored=new MapDisplaySettings();MapPreferences.read(path).apply(new MapLayers(),restored);
            check(!restored.cameraAnimations()&&restored.annotationAnimations(),"independent toggles");
            restored.reset();check(restored.cameraAnimations(),"default");
        }finally{Files.deleteIfExists(path);Files.deleteIfExists(path.getParent());}
        System.out.println("PASS: "+count+" pivot-preserving camera transitions, shortest yaw, interrupt, instant and v6 preferences");
    }
}
