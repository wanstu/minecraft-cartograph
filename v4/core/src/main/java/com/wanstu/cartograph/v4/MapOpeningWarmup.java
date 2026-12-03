package com.wanstu.cartograph.v4;

import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

/** A one-shot, bounded CPU-only warmup before the first map opening.
 * Uses normal versioned observations; never generates or prioritizes saved chunks. */
public final class MapOpeningWarmup {
    private static final int MAX_KEYS=24,MAX_TURNS=40;
    private List<Key> keys;
    private int turns;
    private boolean finished;
    public boolean finished(){return finished;}
    public void tick(MapPresentationClient pages,java.util.function.Supplier<List<Key>> view,boolean idle){
        if(finished)return;
        if(!idle)return;
        if(keys==null){
            var visible=view.get();
            var requested=MapTileCoverage.requests(visible,visible.size()+64,false);
            keys=List.copyOf(requested.subList(0,Math.min(MAX_KEYS,requested.size())));
        }
        pages.tick(keys);
        if(++turns>=MAX_TURNS||keys.stream().allMatch(k->pages.get(k)!=null)){
            finished=true;
            pages.suspend();
        }
    }
    /** Let the first real frame take over matching in-flight reads. */
    public void opened(){finished=true;}
}
