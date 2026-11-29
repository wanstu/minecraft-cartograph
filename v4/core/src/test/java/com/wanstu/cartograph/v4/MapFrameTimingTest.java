package com.wanstu.cartograph.v4;
public final class MapFrameTimingTest{
    static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}
    public static void main(String[] args){
        var w=new MapFrameTiming();
        long start=10;
        check(w.frame(start,start+1000)==null,"first frame baseline");
        for(int i=1;i<=120;i++){
            start+=i*1_000_000L;
            var stats=w.frame(start,start+(i+1)*1000L);
            if(i<120)check(stats==null,"window boundary");
            else{
                check(stats.samples()==120&&stats.intervalMean()==60_500_000L&&stats.intervalP95()==114_000_000L&&stats.intervalP99()==119_000_000L&&stats.intervalMax()==120_000_000L,"interval statistics");
                check(stats.workMean()==60_500L&&stats.workP95()==114_000L&&stats.workP99()==119_000L&&stats.workMax()==120_000L,"prior callback statistics");
                check(stats.over33ms()==87&&stats.over50ms()==70,"slow intervals");
            }
        }
        for(int i=1;i<=120;i++){start+=1_000_000L;var stats=w.frame(start,start+1000);if(i==120)check(stats.samples()==120&&stats.intervalMax()==1_000_000L&&stats.workMax()==121_000L,"next window");}
        w.reset();start+=99_000_000_000L;check(w.frame(start,start+100)==null,"exclude time outside map");
        try{w.frame(start,start+10);throw new AssertionError("overlap accepted");}catch(IllegalArgumentException expected){}
        System.out.println("PASS: bounded frame intervals, paired previous CPU work, exact statistics, reset, overlap rejection");
    }
}
