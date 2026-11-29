package com.wanstu.cartograph.v4;
public final class RuntimeTimingWindowTest {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        var w=new RuntimeTimingWindow();
        for(int i=200;i>=1;i--)check(w.add(i*1_000_000L,i*1000L,i%40,i%3)==(i==1),"window boundary");
        var a=w.drain();
        check(a.samples()==200&&a.tickMean()==100_500_000L&&a.tickP95()==190_000_000L&&a.tickP99()==198_000_000L&&a.tickMax()==200_000_000L,"tick exact statistics");
        check(a.captureMean()==100500&&a.captureP95()==190000&&a.captureP99()==198000&&a.captureMax()==200000,"capture exact statistics");
        check(a.over50ms()==150&&a.peakQueue()==39&&a.highPressureTicks()==67,"pressure statistics");
        w.add(1000,100,0,0);
        var b=w.drain();
        check(b.samples()==1&&b.tickP99()==1000&&b.captureP95()==100&&b.over50ms()==0&&b.peakQueue()==0&&b.highPressureTicks()==0,"no stale window values");
        try{w.add(1,2,0,0);throw new AssertionError("invalid capture duration");}catch(IllegalArgumentException expected){}
        System.out.println("PASS: bounded timing window, exact percentiles, pressure counters, reset and validation");
    }
}
