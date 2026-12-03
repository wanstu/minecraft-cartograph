package com.wanstu.cartograph.v4;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

/** One optional leaf-page read, after the pointer dwells. No new terrain collection.
 * Render-thread owned; stale completions never replace the currently selected column. */
public final class MapCursorProbe implements AutoCloseable {
    public record Observation(Page page,long sequence){}
    public record Detail(int height,String biome){}
    private static final long DWELL=300_000_000L, CHECK=1_000_000_000L;
    private final PresentationChanges changes;
    private final Function<Key,CompletableFuture<Observation>> source;
    private Key key;
    private int x,z;
    private long since,checked;
    private Observation cached;
    private CompletableFuture<Observation> pending;
    public MapCursorProbe(PresentationChanges changes,Function<Key,CompletableFuture<Observation>> source){
        this.changes=Objects.requireNonNull(changes);this.source=Objects.requireNonNull(source);
    }
    public Detail update(int x,int z,long now){
        var cell=new GeographicPyramid.Cell(0,x,z);
        var next=Key.of(cell);
        if(!next.equals(key)){
            clear();key=next;this.x=x;this.z=z;since=now;
        }else if(this.x!=x||this.z!=z){
            this.x=x;this.z=z;since=now;
        }
        if(pending!=null&&pending.isDone()){
            try{
                var result=pending.join();
                if(result!=null&&key.equals(result.page().key())&&!changes.since(result.sequence()).affects(key)){
                    cached=result;checked=now;
                }
            }catch(RuntimeException ignored){}finally{pending=null;}
            since=now; // pace retries even when optional IO fails
        }
        if(cached!=null&&now-checked>=CHECK){
            var delta=changes.since(cached.sequence());
            if(delta.affects(key)){cached=null;since=now;}
            else cached=new Observation(cached.page(),delta.sequence());
            checked=now;
        }
        if(cached==null){
            if(pending==null&&now-since>=DWELL){
                try{pending=source.apply(key);}catch(RuntimeException ignored){}
                since=now;
            }
            return null;
        }
        var e=cached.page().entryAt(Key.slot(cell));
        if(e==null||e.feature()==null||e.stats().surfaceCount()!=1)return null;
        return new Detail((int)e.stats().surfaceSum(),e.feature().biomeKey());
    }
    public void clear(){
        if(pending!=null)pending.cancel(false);
        pending=null;cached=null;key=null;
    }
    @Override public void close(){clear();}
}
