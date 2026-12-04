package com.wanstu.cartograph.v4;
import java.util.*;

/** Per-book paid marker identities; ordinary world markers remain untouched. */
public final class MapBookGlow {
    public static final int REFILL_TENTHS=1280,COST_TENTHS=10,MAX_TENTHS=10_000_000,MAX_MARKERS=2048;
    private MapBookGlow(){}
    public record State(int balance,Set<UUID> markers){
        public State{
            balance=Math.max(0,Math.min(MAX_TENTHS,balance));
            markers=Set.copyOf(markers);
            if(markers.size()>MAX_MARKERS)throw new IllegalArgumentException("Glow marker capacity");
        }
    }
    public static State refill(State old){
        return old.balance()>MAX_TENTHS-REFILL_TENTHS?old:new State(old.balance()+REFILL_TENTHS,old.markers());
    }
    public static State upgrade(State old,UUID marker,boolean surveyed){
        if(!surveyed||marker==null||old.markers().contains(marker)||old.balance()<COST_TENTHS||old.markers().size()>=MAX_MARKERS)return old;
        var next=new HashSet<>(old.markers());next.add(marker);
        return new State(old.balance()-COST_TENTHS,next);
    }
    public static boolean surveyed(MapBookPageLayout.Bounds bounds,long mask,int x,int z){
        if(!MapBookAnnotations.contains(bounds,x,z))return false;
        int bit=(int)((z-bounds.minZ())/16*8+(x-bounds.minX())/16);
        return (mask&(1L<<bit))!=0;
    }
}
