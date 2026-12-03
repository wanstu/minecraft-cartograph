package com.wanstu.cartograph.v4;
import java.util.*;
import java.util.function.Function;

/** Bounded occlusion checks for symbols. UNKNOWN is not evidence of occlusion.
 * A user's marker remains accessible even when the terrain covers its anchor. */
public final class MapSymbolVisibility{
    public static final int MAX_CHECKS_PER_FRAME=2,MAX_CANDIDATES=256;
    public enum State{VISIBLE,OCCLUDED,UNKNOWN}
    public record Anchor(double x,double y,double z){}
    private final Map<Anchor,State> memo=new HashMap<>();
    private MapCamera camera;
    private Object terrain;
    private int remaining;
    public void begin(MapCamera next,Object parts){
        if(!Objects.equals(camera,next)||!Objects.equals(terrain,parts)){
            memo.clear();camera=next;terrain=parts;
        }
        remaining=MAX_CHECKS_PER_FRAME;
    }
    public State state(Anchor anchor,Function<Anchor,State> query){
        var cached=memo.get(anchor);
        if(cached!=null)return cached;
        if(remaining==0||memo.size()>=MAX_CANDIDATES)return State.UNKNOWN;
        remaining--;
        var result=Objects.requireNonNull(query.apply(anchor));
        memo.put(anchor,result);
        return result;
    }
    public static int markerColor(int rgb,State state){return (state==State.OCCLUDED?0x99000000:0xff000000)|(rgb&0xffffff);}
    public void clear(){memo.clear();camera=null;terrain=null;remaining=0;}
}
