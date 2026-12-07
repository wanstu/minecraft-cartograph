package com.wanstu.cartograph.v4;

import java.util.*;
import com.wanstu.cartograph.v4.MapRenderQuality.Preset;

/** One bounded real-render comparison at fixed camera and viewport; each preset has its own actual geographic precision. */
public final class MapQualityBenchmark {
    public static final int WARMUP=8,SAMPLES=20;
    public static final long TARGET_NANOS=12_000_000L, TIMEOUT_NANOS=45_000_000_000L, TOTAL_TIMEOUT_NANOS=180_000_000_000L;
    public record Measurement(Preset preset,int percent,long median,long p90,int lod,int modelPixels){}
    private final MapRenderQuality quality;
    private final int[] lods;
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
        this.quality=Objects.requireNonNull(quality);this.lods=lods.clone();
        if(lods.length!=Preset.values().length)throw new IllegalArgumentException("Preset LOD count");
        for(int lod:lods)Objects.checkIndex(lod,MapRenderQuality.LEVELS);
        began=phaseBegan=now;
    }
    public int lod(){return lods[preset().ordinal()];}
    public boolean running(){return failure==null&&phase<Preset.values().length;}
    public Preset preset(){return Preset.values()[Math.min(phase,Preset.values().length-1)];}
    public int percent(){return quality.percent(preset(),lod());}
    public int modelPixels(){return quality.modelPixels(preset());}
    public int progress(){return Math.min(100,(phase*(WARMUP+SAMPLES)+frames)*100/(Preset.values().length*(WARMUP+SAMPLES)));}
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
    public Optional<Measurement> recommended(){
        if(running()||failure!=null||results.size()!=Preset.values().length)return Optional.empty();
        return results.stream().filter(m->m.p90()<=TARGET_NANOS)
            .max(Comparator.comparingInt((Measurement m)->-m.lod()).thenComparingInt(Measurement::percent).thenComparingLong(m->-m.p90()))
            .or(()->results.stream().min(Comparator.comparingLong(Measurement::p90)));
    }
}
