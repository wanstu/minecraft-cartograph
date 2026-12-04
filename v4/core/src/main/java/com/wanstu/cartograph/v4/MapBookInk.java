package com.wanstu.cartograph.v4;

import java.util.Arrays;

/** Per-book durable coverage. Integer tenths avoid cumulative floating-point
 * error. The observed mask must come from the authoritative geography archive,
 * never from a predicted chunk or an image preview. */
public final class MapBookInk{
    public static final int SAC_TENTHS=5120,MAX_TENTHS=10_000_000;
    private MapBookInk(){}
    public record State(int balance,long[] inked){
        public State{
            balance=Math.max(0,Math.min(MAX_TENTHS,balance));
            inked=Arrays.copyOf(inked,MapBookPageLayout.MAX_PAGES);
        }
        @Override public long[] inked(){return inked.clone();}
        public long pageMask(int page){return inked[page];}
        public int drawnChunks(){return Arrays.stream(inked).mapToInt(Long::bitCount).sum();}
    }
    public static State refill(State old){
        return refill(old,MapBookResourceRules.INK_DEFAULT,false);
    }
    public static State refill(State old,MapBookResourceRules rules,boolean unlocked){
        if(!rules.canRefill(old.balance(),unlocked))return old;
        return new State(old.balance()+rules.refillTenths(),old.inked);
    }
    /** Spend once for each newly observed, purchased chunk. Bit order is
     * row-major in the 8x8 chunk page. Already inked bits are never cleared. */
    public static State reveal(State old,int page,int purchasedPages,long observed){
        return reveal(old,page,purchasedPages,observed,MapBookResourceRules.INK_DEFAULT,false);
    }
    public static State reveal(State old,int page,int purchasedPages,long observed,MapBookResourceRules rules,boolean unlocked){
        if(page<0||page>=MapBookPageLayout.clampPages(purchasedPages)||!rules.canSpend(old.balance(),unlocked))return old;
        long pending=observed&~old.inked[page];
        if(pending==0)return old;
        long[] masks=old.inked();int balance=old.balance();
        while(pending!=0&&rules.canSpend(balance,unlocked)){
            long bit=Long.lowestOneBit(pending);
            masks[page]|=bit;pending&=~bit;balance-=rules.charge();
        }
        return new State(balance,masks);
    }
    /** Only fully recorded 16x16 chunks in a real L0 archive tile qualify.
     * Tile index is row-major within the atlas page's 4x4 tiles. */
    public static long observedChunks(RegionPageStore.Page tile,int tileIndex){
        if(tile.key().lod()!=0||tileIndex<0||tileIndex>=16)throw new IllegalArgumentException("Atlas tile");
        long mask=0;
        for(int dz=0;dz<2;dz++)for(int dx=0;dx<2;dx++){
            boolean complete=true;
            for(int z=0;z<16&&complete;z++)for(int x=0;x<16;x++){
                var e=tile.entryAt((dz*16+z)*32+dx*16+x);
                if(e==null||e.stats().surfaceCount()!=1){complete=false;break;}
            }
            if(complete)mask|=1L<<((tileIndex/4*2+dz)*8+tileIndex%4*2+dx);
        }
        return mask;
    }
    public static long tileMask(int tileIndex){
        if(tileIndex<0||tileIndex>=16)throw new IllegalArgumentException("Atlas tile");
        int shift=tileIndex/4*16+tileIndex%4*2;
        return 0x303L<<shift;
    }
}
