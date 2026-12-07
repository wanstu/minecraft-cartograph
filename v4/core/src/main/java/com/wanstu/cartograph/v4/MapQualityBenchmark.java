package com.wanstu.cartograph.v4;

import java.util.*;
import com.wanstu.cartograph.v4.MapRenderQuality.Preset;

/** Bounded real-render comparisons at fixed views; each preset has its own actual geographic precision. */
public final class MapQualityBenchmark {
    public static final int WARMUP=8,SAMPLES=20;
    public static final long TARGET_NANOS=12_000_000L, TIMEOUT_NANOS=45_000_000_000L, TOTAL_TIMEOUT_NANOS=180_000_000_000L;
    public record Measurement(Preset preset,int percent,long median,long p90,int lod,int modelPixels){}
    private final MapRenderQuality quality;
    private final int[][] lods;
    private final long began;
    private long phaseBegan;
    private final List<Measurement> results=new ArrayList<>();
    private final long[] samples=new long[SAMPLES];
    private int phase,frames;
    private String failure;
    public MapQualityBenchmark(MapRenderQuality quality,int lod,long now){
        this(quality,new int[]{lod,lod,lod,lod},now);
    }
    public MapQualityBenchmark(MapRenderQuality quality,int[] lods,long now){
        this(quality,new int[][]{lods},now);
    }
    public MapQualityBenchmark(MapRenderQuality quality,int[][] lods,long now){
        this.quality=Objects.requireNonNull(quality);
        if(lods.length<1||lods.length>3)throw new IllegalArgumentException("Scene count");
        this.lods=new int[lods.length][];
        for(int i=0;i<lods.length;i++){
            if(lods[i].length!=Preset.values().length)throw new IllegalArgumentException("Preset LOD count");
            this.lods[i]=lods[i].clone();
            for(int lod:this.lods[i])Objects.checkIndex(lod,MapRenderQuality.LEVELS);
        }
        began=phaseBegan=now;
    }
    public int sceneCount(){return lods.length;}
    public int scene(){return Math.min(phase/Preset.values().length,sceneCount()-1);}
    public int stage(){return phase;}
    public int lod(){return lods[scene()][preset().ordinal()];}
    public boolean running(){return failure==null&&phase<sceneCount()*Preset.values().length;}
    public Preset preset(){return Preset.values()[Math.min(phase,sceneCount()*Preset.values().length-1)%Preset.values().length];}
    public int percent(){return quality.percent(preset(),lod());}
    public int modelPixels(){return quality.modelPixels(preset());}
    public int progress(){return Math.min(100,(phase*(WARMUP+SAMPLES)+frames)*100/(sceneCount()*Preset.values().length*(WARMUP+SAMPLES)));}
    public boolean measuring(){return running()&&frames>=WARMUP;}
    public String failure(){return failure;}
    public List<Measurement> results(){return List.copyOf(results);}
    public void abort(String reason){if(running())failure=Objects.requireNonNull(reason);}
    public void checkTime(long now){if(now-phaseBegan>TIMEOUT_NANOS||now-began>TOTAL_TIMEOUT_NANOS)abort("timeout");}
    public void frame(long elapsed,boolean ready,boolean resolutionApplied,long now){
        checkTime(now);if(!running())return;
        if(!resolutionApplied){abort("fallback");return;}
        if(!ready){frames=0;return;}
        if(elapsed<0)throw new IllegalArgumentException("Elapsed");
        if(frames>=WARMUP)samples[frames-WARMUP]=elapsed;
        if(++frames==WARMUP+SAMPLES){
            Arrays.sort(samples);
            results.add(new Measurement(preset(),percent(),samples[SAMPLES/2-1]+(samples[SAMPLES/2]-samples[SAMPLES/2-1])/2,samples[(int)Math.ceil(SAMPLES*.9)-1],lod(),modelPixels()));
            phase++;frames=0;phaseBegan=now;
        }
    }
    public record Summary(Preset preset,int minLod,int maxLod,int minPercent,int maxPercent,long median,long p90,int worstScene,Measurement worst){}
    public List<Summary> summaries(){
        if(running()||failure!=null||results.size()!=sceneCount()*Preset.values().length)return List.of();
        var summaries=new ArrayList<Summary>();
        for(var p:Preset.values()){
            int minLod=Integer.MAX_VALUE,maxLod=0,minPercent=Integer.MAX_VALUE,maxPercent=0,worstScene=0;
            long median=0;Measurement worst=null;
            for(int scene=0;scene<sceneCount();scene++){
                var m=results.get(scene*Preset.values().length+p.ordinal());
                minLod=Math.min(minLod,m.lod());maxLod=Math.max(maxLod,m.lod());
                minPercent=Math.min(minPercent,m.percent());maxPercent=Math.max(maxPercent,m.percent());
                median=Math.max(median,m.median());
                if(worst==null||m.p90()>worst.p90()){worst=m;worstScene=scene;}
            }
            summaries.add(new Summary(p,minLod,maxLod,minPercent,maxPercent,median,worst.p90(),worstScene,worst));
        }
        return List.copyOf(summaries);
    }
    private int lodSum(Preset p){return Arrays.stream(lods).mapToInt(a->a[p.ordinal()]).sum();}
    private int percentSum(Preset p){return Arrays.stream(lods).mapToInt(a->quality.percent(p,a[p.ordinal()])).sum();}
    public Optional<Measurement> recommended(){
        var summaries=summaries();
        return summaries.stream().filter(m->m.p90()<=TARGET_NANOS)
            .max(Comparator.comparingInt((Summary m)->-lodSum(m.preset())).thenComparingInt(m->percentSum(m.preset())).thenComparingLong(m->-m.p90()))
            .or(()->summaries.stream().min(Comparator.comparingLong(Summary::p90))).map(Summary::worst);
    }
}