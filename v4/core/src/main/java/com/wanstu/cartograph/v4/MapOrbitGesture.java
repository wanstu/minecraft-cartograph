package com.wanstu.cartograph.v4;

/** Captured camera gesture, independent of map panning and panels. */
public final class MapOrbitGesture {
    public static final int BUTTON=2;
    public static final double DEGREES_PER_PIXEL=.45;
    private final int captureButton;
    private MapCamera.World anchor;
    public MapOrbitGesture(){this(BUTTON);}
    public MapOrbitGesture(int captureButton){this.captureButton=captureButton;}
    public void press(boolean allowed,int button,MapCamera.World pivot){
        cancel();
        if(allowed&&button==captureButton)anchor=java.util.Objects.requireNonNull(pivot);
    }
    public boolean active(){return anchor!=null;}
    public MapCamera drag(MapCamera camera,int button,double dx,double dy){
        if(!active()||button!=captureButton||!Double.isFinite(dx)||!Double.isFinite(dy)||dx==0&&dy==0)return camera;
        double yaw=camera.yawDegrees()+dx*DEGREES_PER_PIXEL;
        double elevation=Math.max(30,Math.min(90,camera.elevationDegrees()-dy*DEGREES_PER_PIXEL));
        if(yaw==camera.yawDegrees()&&elevation==camera.elevationDegrees())return camera;
        return camera.orbitAt(yaw,elevation,anchor);
    }
    public void release(int button){if(button==captureButton)cancel();}
    public void cancel(){anchor=null;}
}
