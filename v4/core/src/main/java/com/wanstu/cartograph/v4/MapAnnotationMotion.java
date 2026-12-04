package com.wanstu.cartograph.v4;

/** Presentation-only, continuous screen-space lift. The world anchor never moves. */
public final class MapAnnotationMotion {
    public enum Mode { AUTO, FLAT, FLOATING, SIMPLE }
    public static final long DURATION_NANOS=220_000_000L;
    private double value,start,target;
    private long started;
    private boolean initialized;
    public static double target(Mode mode,double elevation,boolean draft){
        if(draft)return 0;
        return switch(mode){
            case FLAT,SIMPLE->0;
            case FLOATING->1;
            case AUTO->smooth(Math.max(0,Math.min(1,(90-elevation)/30)));
        };
    }
    private static double smooth(double t){return t*t*(3-2*t);}
    public double update(Mode mode,double elevation,boolean animations,boolean draft,long now){
        double next=target(mode,elevation,draft);
        if(!initialized||!animations||draft){initialized=true;value=start=target=next;started=now;return value;}
        value=sample(now);
        if(Double.compare(target,next)!=0){start=value;target=next;started=now;}
        return value;
    }
    private double sample(long now){
        double t=Math.max(0,Math.min(1,(now-started)/(double)DURATION_NANOS));
        return start+(target-start)*smooth(t);
    }
    public static int lift(double amount,int maximum){return (int)Math.round(Math.max(0,Math.min(1,amount))*maximum);}
    public static int alpha(int rgb,int alpha){return (Math.max(0,Math.min(255,alpha))<<24)|(rgb&0xffffff);}
}
