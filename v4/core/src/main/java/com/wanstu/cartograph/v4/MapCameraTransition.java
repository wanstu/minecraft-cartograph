package com.wanstu.cartograph.v4;

/** A bounded, interruptible camera preset animation around an invariant world pivot. */
public final class MapCameraTransition {
    public static final long DURATION_NANOS=220_000_000L;
    private MapCamera start,end;
    private MapCamera.World pivot;
    private long began;
    public boolean active(){return start!=null;}
    public void cancel(){start=end=null;pivot=null;}
    public MapCamera destination(MapCamera current){return active()?end:current;}
    public MapCamera begin(MapCamera current,double yaw,double elevation,MapCamera.World anchor,long now,boolean animate){
        cancel();
        MapCamera next=current.orbitAt(yaw,elevation,anchor);
        if(!animate||current.equals(next))return next;
        start=current;end=next;pivot=anchor;began=now;return current;
    }
    public MapCamera sample(long now){
        if(!active())throw new IllegalStateException("No transition");
        double t=Math.max(0,Math.min(1,(now-began)/(double)DURATION_NANOS));
        if(t>=1){MapCamera result=end;cancel();return result;}
        if(t<=0)return start;
        double eased=t*t*(3-2*t);
        double yawDelta=((end.yawDegrees()-start.yawDegrees()+540)%360)-180;
        return start.orbitAt(start.yawDegrees()+yawDelta*eased,
            start.elevationDegrees()+(end.elevationDegrees()-start.elevationDegrees())*eased,pivot);
    }
}
