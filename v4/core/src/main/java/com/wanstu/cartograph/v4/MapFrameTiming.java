package com.wanstu.cartograph.v4;

import java.util.Arrays;

/** Render-thread-confined optional QA instrumentation. Start-to-start intervals
 * include other client work, pacing and previous draw submission, not GPU timing.
 * CPU work is the prior completed map render callback within each interval. */
public final class MapFrameTiming {
    public static final int SIZE=120;
    private final long[] intervals=new long[SIZE],work=new long[SIZE];
    private final long[][] phases=new long[4][SIZE];
    private final long[] previousPhases=new long[4],phaseSums=new long[4],peakPhases=new long[4];
    private long peakWork;
    private int size,over33,over50;
    private long previousStart,previousWork,intervalSum,workSum;
    private boolean previous;
    public record Stats(int samples,long intervalMean,long intervalP95,long intervalP99,long intervalMax,
                        long workMean,long workP95,long workP99,long workMax,int over33ms,int over50ms,
                        Phase plan,Phase prepare,Phase draw,Phase overlays,Peak peak){}
    public record Phase(long mean,long p95,long p99,long max){}
    /** The four durations from the same slowest CPU callback, not independent maxima. */
    public record Peak(long work,long plan,long prepare,long draw,long overlays){}
    /** Returns a window after SIZE consecutive intervals; first frame establishes a baseline. */
    public Stats frame(long start,long end){
        return frame(start,start,start,start,end);
    }
    public Stats frame(long start,long planEnd,long prepareEnd,long drawEnd,long end){
        long duration=end-start,p=planEnd-start,a=prepareEnd-planEnd,d=drawEnd-prepareEnd,o=end-drawEnd;
        if(duration<0||p<0||a<0||d<0||o<0)throw new IllegalArgumentException("Frame phase duration");
        if(previous){
            long interval=start-previousStart;
            if(interval<previousWork)throw new IllegalArgumentException("Overlapping frames");
            intervals[size]=interval;work[size]=previousWork;
            for(int i=0;i<4;i++){phases[i][size]=previousPhases[i];phaseSums[i]+=previousPhases[i];}
            if(size==0||previousWork>peakWork){peakWork=previousWork;System.arraycopy(previousPhases,0,peakPhases,0,4);}
            size++;
            intervalSum+=interval;workSum+=previousWork;
            if(interval>33_333_333L)over33++;
            if(interval>50_000_000L)over50++;
        }
        previous=true;previousStart=start;previousWork=duration;
        previousPhases[0]=p;previousPhases[1]=a;previousPhases[2]=d;previousPhases[3]=o;
        if(size<SIZE)return null;
        Arrays.sort(intervals);Arrays.sort(work);
        var stats=new Stats(size,intervalSum/size,percentile(intervals,95),percentile(intervals,99),intervals[size-1],
            workSum/size,percentile(work,95),percentile(work,99),work[size-1],over33,over50,phase(0),phase(1),phase(2),phase(3),
            new Peak(peakWork,peakPhases[0],peakPhases[1],peakPhases[2],peakPhases[3]));
        clearWindow();
        return stats;
    }
    /** Reopening/resize or a skipped draw must not measure time spent away from the map. */
    public void reset(){previous=false;clearWindow();}
    private void clearWindow(){size=over33=over50=0;intervalSum=workSum=peakWork=0;Arrays.fill(phaseSums,0);}
    private Phase phase(int i){
        long[] values=phases[i];Arrays.sort(values);
        return new Phase(phaseSums[i]/SIZE,percentile(values,95),percentile(values,99),values[SIZE-1]);
    }
    private static long percentile(long[] values,int p){return values[(SIZE*p+99)/100-1];}
}
