package com.wanstu.cartograph.v4;

import java.util.Arrays;

/** Server-thread-confined, fixed-size QA timing window. All values are nanoseconds.
 * Observed tick time excludes inter-tick sleep; capture time is a subset of tick time. */
public final class RuntimeTimingWindow {
    public static final int SIZE=200;
    private final long[] ticks=new long[SIZE],capture=new long[SIZE];
    private int size,over50,peakQueue,highPressure;
    private long tickSum,captureSum;
    public record Stats(int samples,long tickMean,long tickP95,long tickP99,long tickMax,
                        long captureMean,long captureP95,long captureP99,long captureMax,
                        int over50ms,int peakQueue,int highPressureTicks){}
    public boolean add(long tickNanos,long captureNanos,int queue,int pressure){
        if(size==SIZE)throw new IllegalStateException("Timing window full");
        if(tickNanos<0||captureNanos<0||captureNanos>tickNanos||queue<0||pressure<0||pressure>2)
            throw new IllegalArgumentException("Timing sample");
        ticks[size]=tickNanos;capture[size]=captureNanos;size++;
        tickSum+=tickNanos;captureSum+=captureNanos;
        if(tickNanos>50_000_000L)over50++;
        peakQueue=Math.max(peakQueue,queue);
        if(pressure==2)highPressure++;
        return size==SIZE;
    }
    public Stats drain(){
        if(size==0)throw new IllegalStateException("Empty timing window");
        Arrays.sort(ticks,0,size);Arrays.sort(capture,0,size);
        var stats=new Stats(size,tickSum/size,percentile(ticks,95),percentile(ticks,99),ticks[size-1],
            captureSum/size,percentile(capture,95),percentile(capture,99),capture[size-1],over50,peakQueue,highPressure);
        size=over50=peakQueue=highPressure=0;tickSum=captureSum=0;
        return stats;
    }
    private long percentile(long[] values,int p){return values[(size*p+99)/100-1];}
}
