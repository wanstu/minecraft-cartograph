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
        if(old.balance()>MAX_TENTHS-SAC_TENTHS)return old;
        return new State(old.balance()+SAC_TENTHS,old.inked);
    }
    /** Spend once for each newly observed, purchased chunk. Bit order is
     * row-major in the 8x8 chunk page. Already inked bits are never cleared. */
    public static State reveal(State old,int page,int purchasedPages,long observed){
        if(page<0||page>=MapBookPageLayout.clampPages(purchasedPages)||old.balance()==0)return old;
        long pending=observed&~old.inked[page];
        if(pending==0)return old;
        long[] masks=old.inked();int balance=old.balance();
        while(pending!=0&&balance>0){
            long bit=Long.lowestOneBit(pending);
            masks[page]|=bit;pending&=~bit;balance--;
        }
        return new State(balance,masks);
    }
}
