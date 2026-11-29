package com.wanstu.cartograph.v4;

import java.util.Arrays;

/** Render-thread-confined optional QA instrumentation. Start-to-start intervals
 * include other client work, pacing and previous draw submission, not GPU timing.
 * CPU work is the prior completed map render callback within each interval. */
public final class MapFrameTiming {
    public static final int SIZE=120;
    private final long[] intervals=new long[SIZE],work=new long[SIZE];
    private int size,over33,over50;
    private long previousStart,previousWork,intervalSum,workSum;
    private boolean previous;
    public record Stats(int samples,long intervalMean,long intervalP95,long intervalP99,long intervalMax,
                        long workMean,long workP95,long workP99,long workMax,int over33ms,int over50ms){}
    /** Returns a window after SIZE consecutive intervals; first frame establishes a baseline. */
    public Stats frame(long start,long end){
        long duration=end-start;
        if(duration<0)throw new IllegalArgumentException("Frame duration");
        if(previous){
            long interval=start-previousStart;
            if(interval<previousWork)throw new IllegalArgumentException("Overlapping frames");
            intervals[size]=interval;work[size]=previousWork;size++;
            intervalSum+=interval;workSum+=previousWork;
            if(interval>33_333_333L)over33++;
            if(interval>50_000_000L)over50++;
        }
        previous=true;previousStart=start;previousWork=duration;
        if(size<SIZE)return null;
        Arrays.sort(intervals);Arrays.sort(work);
        var stats=new Stats(size,intervalSum/size,percentile(intervals,95),percentile(intervals,99),intervals[size-1],
            workSum/size,percentile(work,95),percentile(work,99),work[size-1],over33,over50);
        size=over33=over50=0;intervalSum=workSum=0;
        return stats;
    }
    /** Reopening/resize or a skipped draw must not measure time spent away from the map. */
    public void reset(){previous=false;size=over33=over50=0;intervalSum=workSum=0;}
    private static long percentile(long[] values,int p){return values[(SIZE*p+99)/100-1];}
}
