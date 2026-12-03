package com.wanstu.cartograph.v4;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.function.LongSupplier;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

/** Render-thread-owned, nonblocking CPU page residency. No world or filesystem calls. */
public final class MapPresentationClient implements AutoCloseable {
    /** Journal sequence observed on the geographic owner when this raster was read. */
    public record Observation(MapRaster raster,long sequence){
        public Observation{Objects.requireNonNull(raster);if(sequence<0)throw new IllegalArgumentException("Observation sequence");}
    }
    public record Metrics(int resident,int pending,long requests,long accepted,long discarded,long failures,
                          long offView,long superseded,long lostHistory,long closedDiscarded,long coalescedRetries,int coolingPages){}
    private final PresentationChanges changes;
    private final Function<Key,CompletableFuture<Observation>> source;
    private final int capacity,concurrency;
    private final LinkedHashMap<Key,MapRaster> cache=new LinkedHashMap<>();
    private final Map<Key,CompletableFuture<Observation>> pending=new HashMap<>();
    private final Map<Key,Long> retry=new HashMap<>();
    // Bounded by the current desired plan. Oldest-issued eligible key wins
    // within each priority tier, so a continuously changing page cannot hog it.
    private final Map<Key,Long> lastIssued=new HashMap<>();
    // Only repeatedly superseded coarse pages are paced. Deadlines are fixed,
    // never extended by incoming changes, so quiet periods are not required.
    private static final int COARSE_LOD=7;
    private static final long COALESCE_NANOS=750_000_000L;
    private record Burst(int misses,long since){}
    private final Map<Key,Burst> bursts=new HashMap<>();
    private final LongSupplier clock;
    private long now,coalescedRetries;
    private long seen,requests,accepted,discarded,failures,frame,revision,attempts;
    private long offView,superseded,lostHistory,closedDiscarded;
    // A fully resident, unchanged request plan already has the correct LRU order.
    // Keep immutable snapshots so mutable callers cannot bypass plan validation.
    private List<Key> settledWanted=List.of(),settledUrgent=List.of();
    private long settledRevision=-1,settledFrames;
    private boolean closed;
    private final Thread owner=Thread.currentThread();
    public MapPresentationClient(PresentationChanges changes,Function<Key,CompletableFuture<MapRaster>> source,int capacity,int concurrency){
        this(changes,capacity,concurrency,k->{
            long requested=changes.sequence();
            return source.apply(k).thenApply(raster->new Observation(raster,requested));
        },System::nanoTime);
    }
    public static MapPresentationClient stamped(PresentationChanges changes,Function<Key,CompletableFuture<Observation>> source,int capacity,int concurrency){
        return stamped(changes,source,capacity,concurrency,System::nanoTime);
    }
    static MapPresentationClient stamped(PresentationChanges changes,Function<Key,CompletableFuture<Observation>> source,int capacity,int concurrency,LongSupplier clock){
        return new MapPresentationClient(changes,capacity,concurrency,source,clock);
    }
    private MapPresentationClient(PresentationChanges changes,int capacity,int concurrency,Function<Key,CompletableFuture<Observation>> source,LongSupplier clock){
        this.changes=Objects.requireNonNull(changes);this.source=Objects.requireNonNull(source);this.clock=Objects.requireNonNull(clock);
        if(capacity<1||concurrency<1||concurrency>capacity)throw new IllegalArgumentException("Presentation budget");
        this.capacity=capacity;this.concurrency=concurrency;seen=changes.sequence();
    }
    private void owner(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Presentation owner");}
    private void synchronizeChanges(){
        var delta=changes.since(seen);seen=delta.sequence();
        if(delta.reset()){
            if(!cache.isEmpty())revision++;cache.clear();retry.clear();bursts.clear();
        }else if(!delta.shards().isEmpty()){
            // Check bounded resident/in-flight sets, never enumerate all fine
            // pages of a newly published shard on the render thread.
            int before=cache.size();cache.keySet().removeIf(delta::affects);
            revision+=before-cache.size();
            retry.keySet().removeIf(delta::affects);
        }else for(Key key:delta.keys()){
            if(cache.remove(key)!=null)revision++;retry.remove(key);
        }
    }
    private void touch(Key key){var r=cache.get(key);if(r!=null)cache.putLast(key,r);}
    /** Only plan requests. Previously resident pages remain available across pans and styles. */
    public void tick(List<Key> wanted){tick(wanted,wanted);}
    /** Urgent visible/parent keys precede speculative neighbors. */
    public void tick(List<Key> wanted,List<Key> urgent){
        owner();if(closed)throw new IllegalStateException("Presentation closed");if(wanted.size()>capacity)throw new IllegalArgumentException("View exceeds residency");
        frame++;now=clock.getAsLong();synchronizeChanges();
        if(settledRevision==revision&&pending.isEmpty()&&
           settledWanted.equals(wanted)&&settledUrgent.equals(urgent)){
            settledFrames++;return;
        }
        settledRevision=-1;
        var desired=new HashSet<>(wanted);
        if(urgent.size()>wanted.size()||!desired.containsAll(urgent))throw new IllegalArgumentException("Urgent outside plan");
        retry.keySet().removeIf(k->!desired.contains(k));
        lastIssued.keySet().removeIf(k->!desired.contains(k));
        bursts.keySet().removeIf(k->!desired.contains(k));
        for(Key key:wanted)touch(key);
        var it=pending.entrySet().iterator();
        while(it.hasNext()){
            var item=it.next();var future=item.getValue();Key key=item.getKey();
            // A camera jump must not wait for obsolete IO/raster jobs to finish.
            // These are disposable presentation reads, never archive writes.
            // Keep overlapping desired requests, but cancel off-view work before
            // admitting the new view in this same render frame.
            if(!desired.contains(key)){
                it.remove();future.cancel(false);discarded++;offView++;continue;
            }
            if(!future.isDone())continue;
            it.remove();
            try{
                Observation observed=future.join();
                if(observed==null||!key.equals(observed.raster().key()))throw new IllegalStateException("Mismatched page");
                // A queued read may execute AFTER an invalidation. Accept that
                // fresh observation, but never one superseded after its read.
                var delta=changes.since(observed.sequence());
                if(delta.affects(key)){
                    discarded++;
                    if(delta.reset()){lostHistory++;bursts.remove(key);}
                    else{
                        superseded++;
                        if(key.lod()>=COARSE_LOD){
                            var previous=bursts.get(key);
                            int misses=previous==null?1:2;
                            bursts.put(key,new Burst(misses,now));
                            if(misses==2)coalescedRetries++;
                        }
                    }
                    continue;
                }
                MapRaster raster=observed.raster();
                while(cache.size()>=capacity){var oldest=cache.keySet().iterator();oldest.next();oldest.remove();}
                cache.put(key,raster);retry.remove(key);bursts.remove(key);accepted++;revision++;
            }catch(CompletionException|IllegalStateException e){failures++;retry.put(key,frame+30);}
        }
        // Protect visible resident pages from eviction by late arrivals.
        for(Key key:wanted)touch(key);
        issue(urgent);
        if(urgent!=wanted&&pending.size()<concurrency)issue(wanted);
        if(pending.isEmpty()&&cache.keySet().containsAll(desired)){
            settledWanted=List.copyOf(wanted);
            settledUrgent=urgent==wanted?settledWanted:List.copyOf(urgent);
            settledRevision=revision;
        }
    }
    long settledFrames(){owner();return settledFrames;}
    private void issue(List<Key> ordered){
        while(pending.size()<concurrency){
            Key next=null;long oldest=Long.MAX_VALUE;
            for(Key key:ordered){
                if(cache.containsKey(key)||pending.containsKey(key)||retry.getOrDefault(key,0L)>frame||cooling(key))continue;
                long issued=lastIssued.getOrDefault(key,0L);
                if(issued<oldest){next=key;oldest=issued;if(oldest==0)break;}
            }
            if(next==null)return;
            lastIssued.put(next,++attempts);
            try{pending.put(next,Objects.requireNonNull(source.apply(next)));requests++;}
            catch(RuntimeException e){failures++;retry.put(next,frame+30);}
        }
    }
    private boolean cooling(Key key){
        var burst=bursts.get(key);
        return burst!=null&&burst.misses()==2&&now-burst.since()<COALESCE_NANOS;
    }
    public MapRaster get(Key key){owner();return cache.get(key);}
    /** Include resident authoritative empty pages in sparse fallback branches. */
    public void addEmptyKeys(Set<Key> keys){
        owner();
        for(var e:cache.entrySet())if(e.getValue().empty())keys.add(e.getKey());
    }
    public long revision(){owner();return revision;}
    public Metrics metrics(){owner();return new Metrics(cache.size(),pending.size(),requests,accepted,discarded,failures,offView,superseded,lostHistory,closedDiscarded,coalescedRetries,(int)bursts.keySet().stream().filter(this::cooling).count());}
    /** Stop requesting pages while hidden; retain resident pages and completed
     * observations for the next visible frame. Cancellation never interrupts IO. */
    public void suspend(){
        owner();if(closed)return;
        var it=pending.entrySet().iterator();
        while(it.hasNext()){
            var future=it.next().getValue();
            if(!future.isDone()&&future.cancel(false)){it.remove();discarded++;}
        }
        settledRevision=-1;
    }
    @Override public void close(){
        owner();if(closed)return;closed=true;
        // Drop references immediately; the shared IO owner may finish its read jobs.
        // Do not interrupt the worker or cancel durable operations.
        closedDiscarded+=pending.size();discarded+=pending.size();pending.clear();cache.clear();retry.clear();lastIssued.clear();bursts.clear();settledWanted=settledUrgent=List.of();settledRevision=-1;revision++;
    }
}
