package com.wanstu.cartograph.v4;
public final class MapOrbitGestureTest{
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void close(double a,double b){check(Math.abs(a-b)<1e-6,"anchor "+a+" != "+b);}
    public static void main(String[] args){
        var start=new MapCamera(-1000,280,2000,2,0,90);
        var anchor=new MapCamera.World(-980,74,1980);
        var screen=start.project(anchor);int count=0;
        for(int yaw=0;yaw<360;yaw+=7)for(int tilt=30;tilt<=90;tilt+=3){
            var c=start.orbitAt(yaw,tilt,anchor);var now=c.project(anchor);
            close(screen.x(),now.x());close(screen.y(),now.y());close(c.y(),anchor.y());count++;
        }
        var gesture=new MapOrbitGesture();gesture.press(false,2,anchor);
        check(gesture.drag(start,2,30,30).equals(start),"UI capture denied");
        gesture.press(true,2,anchor);check(gesture.active(),"captured");
        var camera=start;
        for(int i=0;i<800;i++)camera=gesture.drag(camera,2,1,1);
        close(camera.yawDegrees(),0);close(camera.elevationDegrees(),30);
        close(camera.project(anchor).x(),screen.x());close(camera.project(anchor).y(),screen.y());
        check(gesture.drag(camera,0,20,20).equals(camera),"left not orbit");
        camera=gesture.drag(camera,2,0,-1000);close(camera.elevationDegrees(),90);
        gesture.release(2);check(!gesture.active()&&gesture.drag(camera,2,20,20).equals(camera),"release");
        gesture.press(true,2,anchor);gesture.cancel();check(!gesture.active(),"cancel");
        System.out.println("PASS: "+count+" free-angle pivot cases, full rotation, clamp, input isolation and release");
    }
}
