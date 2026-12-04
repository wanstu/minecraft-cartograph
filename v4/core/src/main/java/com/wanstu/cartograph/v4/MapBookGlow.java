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
        return refill(old,MapBookResourceRules.GLOW_DEFAULT,false);
    }
    public static State refill(State old,MapBookResourceRules rules,boolean unlocked){
        return rules.canRefill(old.balance(),unlocked)?new State(old.balance()+rules.refillTenths(),old.markers()):old;
    }
    public static State upgrade(State old,UUID marker,boolean surveyed){
        return upgrade(old,marker,surveyed,MapBookResourceRules.GLOW_DEFAULT,false);
    }
    public static State upgrade(State old,UUID marker,boolean surveyed,MapBookResourceRules rules,boolean unlocked){
        if(!surveyed||marker==null||old.markers().contains(marker)||!rules.canSpend(old.balance(),unlocked)||old.markers().size()>=MAX_MARKERS)return old;
        var next=new HashSet<>(old.markers());next.add(marker);
        return new State(old.balance()-rules.charge(),next);
    }
    public static boolean surveyed(MapBookPageLayout.Bounds bounds,long mask,int x,int z){
        if(!MapBookAnnotations.contains(bounds,x,z))return false;
        int bit=(int)((z-bounds.minZ())/16*8+(x-bounds.minX())/16);
        return (mask&(1L<<bit))!=0;
    }
}
