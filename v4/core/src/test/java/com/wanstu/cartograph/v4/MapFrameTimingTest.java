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
        w.reset();start=0;
        for(int i=0;i<=120;i++){
            long plan=i==20?10_000:100,prepare=i==40?20_000:200,draw=i==60?30_000:300,overlay=i==80?40_000:400;
            var stats=w.frame(start,start+plan,start+plan+prepare,start+plan+prepare+draw,start+plan+prepare+draw+overlay);
            start+=100_000;
            if(i==120){
                check(stats.plan().max()==10_000&&stats.prepare().max()==20_000&&stats.draw().max()==30_000&&stats.overlays().max()==40_000,"independent phase maxima");
                check(stats.peak().work()==40_600&&stats.peak().plan()==100&&stats.peak().prepare()==200&&stats.peak().draw()==300&&stats.peak().overlays()==40_000,"same frame peak attribution");
                check(stats.plan().p95()==100&&stats.prepare().p99()==200,"phase percentiles");
            }
        }
        w.reset();check(w.frame(100,110,120,130,140)==null,"phase reset");
        try{w.frame(200,210,205,230,240);throw new AssertionError("invalid phase accepted");}catch(IllegalArgumentException expected){}
        System.out.println("PASS: bounded frame intervals, paired previous CPU work, exact statistics, reset, overlap rejection");
    }
}
