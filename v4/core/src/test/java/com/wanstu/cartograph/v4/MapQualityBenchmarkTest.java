package com.wanstu.cartograph.v4;

import com.wanstu.cartograph.v4.MapRenderQuality.Preset;

public final class MapQualityBenchmarkTest {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static MapQualityBenchmark run(MapRenderQuality q,int lod,long[] times){
        var bench=new MapQualityBenchmark(q,lod,0);
        long now=0;
        for(var preset:Preset.values()){
            check(bench.preset()==preset&&bench.percent()==q.percent(preset,lod),"uses custom preset");
            for(int i=0;i<MapQualityBenchmark.WARMUP;i++){
                check(!bench.measuring(),"warmup excluded");
                bench.frame(100_000_000,true,true,now+=1_000_000);
            }
            for(int i=0;i<MapQualityBenchmark.SAMPLES;i++){
                check(bench.measuring(),"sample frame");
                bench.frame(times[preset.ordinal()],true,true,now+=1_000_000);
            }
        }
        check(!bench.running()&&bench.progress()==100&&bench.results().size()==4,"completed");
        for(var m:bench.results())check(m.median()==times[m.preset().ordinal()]&&m.p90()==m.median(),"statistics");
        return bench;
    }
    public static void main(String[] args){
        var q=MapRenderQuality.defaults().with(Preset.HIGH,0,120).with(Preset.SMOOTH,0,140);
        var b=run(q,0,new long[]{11_000_000,8_000_000,10_000_000,4_000_000});
        check(b.recommended().orElseThrow().preset()==Preset.SMOOTH,"highest measured custom resolution under budget");
        b=run(q,0,new long[]{13_000_000,14_000_000,15_000_000,16_000_000});
        check(b.recommended().orElseThrow().preset()==Preset.HIGH,"fastest fallback if none meets budget");
        var models=new MapQualityBenchmark(q,new int[]{1,2,3,4},0);
        for(var preset:Preset.values()){
            check(models.lod()==preset.ordinal()+1&&models.percent()==q.percent(preset,models.lod()),"actual model stage LOD");
            for(int i=0;i<MapQualityBenchmark.WARMUP+MapQualityBenchmark.SAMPLES;i++)models.frame(8_000_000,true,true,1);
        }
        check(models.recommended().orElseThrow().preset()==Preset.HIGH,"actual model LOD priority");

        b=new MapQualityBenchmark(q,3,0);
        for(int i=0;i<8;i++)b.frame(1,true,true,i);
        check(b.measuring(),"warmed");
        b.frame(1,false,true,9);check(!b.measuring()&&b.progress()==0,"unstable terrain resets stage");
        b.frame(1,true,false,10);check(!b.running()&&"fallback".equals(b.failure())&&b.recommended().isEmpty(),"resolution fallback rejects result");
        b=new MapQualityBenchmark(q,3,0);b.checkTime(MapQualityBenchmark.TIMEOUT_NANOS+1);
        check(!b.running()&&"timeout".equals(b.failure()),"bounded duration");
        // Low background FPS and slow page arrival can exceed the old 30s global limit.
        // Each preset still needs every warmup and stable sample; no timeout can fabricate a result.
        b=new MapQualityBenchmark(q,3,0);
        long clock=0;
        for(var preset:Preset.values()){
            for(int i=0;i<16;i++)b.frame(10_000_000,false,true,clock+=500_000_000L);
            for(int i=0;i<MapQualityBenchmark.WARMUP+MapQualityBenchmark.SAMPLES;i++)b.frame(10_000_000,true,true,clock+=500_000_000L);
            check(b.results().size()==preset.ordinal()+1,"slow stable preset measured");
        }
        check(clock>30_000_000_000L&&b.failure()==null&&b.recommended().isPresent(),"slow startup and background frame rate");
        b=new MapQualityBenchmark(q,3,0);
        for(int i=0;i<MapQualityBenchmark.WARMUP+MapQualityBenchmark.SAMPLES;i++)b.frame(1,true,true,1_000_000_000L+i);
        b.checkTime(1_000_000_000L+MapQualityBenchmark.TIMEOUT_NANOS+100);
        check("timeout".equals(b.failure())&&b.results().size()==1&&b.recommended().isEmpty(),"stalled later preset never recommends partial results");
        b=new MapQualityBenchmark(q,3,0);b.abort("cancelled");check(!b.running()&&b.recommended().isEmpty(),"cancelled no recommendation");
        b=new MapQualityBenchmark(q,3,0);
        for(int i=0;i<8;i++)b.frame(1,true,true,i);
        for(int i=0;i<20;i++)b.frame(i<17?5_000_000:20_000_000,true,true,10+i);
        check(b.results().getFirst().median()==5_000_000&&b.results().getFirst().p90()==20_000_000,"tail latency not hidden by median");
        check(q.selected()==Preset.BALANCED&&q.percent(Preset.SMOOTH,0)==140,"draft immutable");
        var multi=new MapQualityBenchmark(q,new int[][]{{0,1,2,3},{1,2,3,4},{2,3,4,5}},0);
        for(int scene=0;scene<3;scene++)for(var preset:Preset.values()){
            check(multi.scene()==scene&&multi.preset()==preset&&multi.lod()==scene+preset.ordinal(),"scene order and LOD");
            long elapsed=scene==2&&preset==Preset.HIGH?18_000_000L:8_000_000L;
            for(int i=0;i<MapQualityBenchmark.WARMUP+MapQualityBenchmark.SAMPLES;i++)multi.frame(elapsed,true,true,1);
            if(multi.running())check(multi.recommended().isEmpty(),"no partial recommendation");
        }
        check(multi.results().size()==12&&multi.progress()==100&&multi.summaries().size()==4,"all scenes completed");
        check(multi.summaries().getFirst().p90()==18_000_000L&&multi.summaries().getFirst().worstScene()==2,"worst scene retained");
        check(multi.recommended().orElseThrow().preset()==Preset.BALANCED,"reject high preset with slow scene");

        System.out.println("PASS: four custom presets, warmup exclusion, median/P90, highest quality and fastest fallback, unstable/fallback/timeout/cancel");
    }
}
