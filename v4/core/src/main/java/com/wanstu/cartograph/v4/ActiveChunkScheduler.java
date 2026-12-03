package com.wanstu.cartograph.v4;

import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.CapturePump.*;

/**
 * Per-dimension server-thread scheduler. Real chunk lifecycle events feed this
 * independently of players, tickets' cause, viewport or map-open state.
 * No world access, disk access or forced chunk loading in the scheduler.
 */
public final class ActiveChunkScheduler implements Source {
    public record Position(int x,int z){}
    public record InactiveDirty(Position position,long revision){}
    public record LoadProbe(Position position,long revision){}
    @FunctionalInterface public interface LoadedCapture {
        /** Must use a non-loading lookup; return null if no longer available. */
        Capture begin(Ticket ticket);
    }
    @FunctionalInterface public interface SavedHandoff {
        /** Nonblocking acceptance by the saved-world dirty index; false means retain for retry. */
        boolean offer(InactiveDirty dirty);
    }
    public record Metrics(int active,int queuedDirty,int queuedReview,int reserved,int inactivePending,
                          long dirtyStarts,long reviewStarts,long staleReceipts,int paused,int pendingSaveReviews,int pendingCacheReviews){}
    private static final class State {
        final Position pos;
        long revision,due,eligible,reviewDue;
        boolean dirty,mutation,paused,saveReview,baseline,cacheProbeEligible,cacheReview;
        // Null means full capture; non-null is an exact union of observed columns.
        BitSet columns;
        int unavailableFailures;
        Ticket ticket;
        long reservedRevision;
        State(Position pos,long revision){this.pos=pos;this.revision=revision;}
    }
    private static final Comparator<State> ORDER=Comparator.comparingLong((State s)->s.due)
        .thenComparingInt(s->s.pos.x).thenComparingInt(s->s.pos.z);
    private final Map<Position,State> active=new HashMap<>();
    private static final int CLEAN_LIMIT=8192;
    private final LinkedHashMap<Position,Boolean> cleanUnloaded=new LinkedHashMap<>();
    private final NavigableSet<State> dirtyQueue=new TreeSet<>(ORDER),reviewQueue=new TreeSet<>(ORDER),mutationQueue=new TreeSet<>(ORDER);
    private final LinkedHashMap<Position,Long> inactive=new LinkedHashMap<>();
    private record Handoff(long revision,CompletableFuture<SavedDirtyIndex.Work> receipt){}
    private final Map<Position,Handoff> handoffs=new HashMap<>();
    private final Thread owner=Thread.currentThread();
    private final LoadedCapture factory;
    private final long reviewInterval,retryInterval;
    private final int dirtyBurst;
    private long now,sequence,dirtyStarts,reviewStarts,staleReceipts;
    private int consecutiveDirty,reserved,paused,pendingSaveReviews,pendingCacheReviews;
    private Position focus,viewportFocus;
    private int localCursor,viewportCursor,viewportTurn;
    private boolean preferLocal=true,preferMutation=true;
    private static final int FOCUS_RADIUS=32,FOCUS_SPAN=FOCUS_RADIUS*2+1;
    private static final List<Position> LOCAL_OFFSETS=localOffsets();
    private static final int[][] OFFSET_INDEX=offsetIndex();
    private static List<Position> localOffsets(){
        List<Position> offsets=new ArrayList<>(FOCUS_SPAN*FOCUS_SPAN);
        for(int z=-FOCUS_RADIUS;z<=FOCUS_RADIUS;z++)
            for(int x=-FOCUS_RADIUS;x<=FOCUS_RADIUS;x++)offsets.add(new Position(x,z));
        // Keep the immediate 7x7 neighborhood strictly ahead of outer rings,
        // then expand radially across the full 32-chunk loaded horizon.
        offsets.sort(Comparator.comparingInt((Position p)->Math.max(Math.abs(p.x),Math.abs(p.z))<=3?0:1)
            .thenComparingInt(p->p.x*p.x+p.z*p.z)
            .thenComparingInt(Position::x).thenComparingInt(Position::z));
        return List.copyOf(offsets);
    }
    private static int[][] offsetIndex(){
        int[][] table=new int[FOCUS_SPAN][FOCUS_SPAN];
        for(int i=0;i<LOCAL_OFFSETS.size();i++){
            Position p=LOCAL_OFFSETS.get(i);
            table[p.z+FOCUS_RADIUS][p.x+FOCUS_RADIUS]=i;
        }
        return table;
    }
    private void rewindFocus(Position p){
        if(focus!=null){
            long dx=(long)p.x-focus.x,dz=(long)p.z-focus.z;
            if(Math.abs(dx)<=FOCUS_RADIUS&&Math.abs(dz)<=FOCUS_RADIUS)
                localCursor=Math.min(localCursor,OFFSET_INDEX[(int)dz+FOCUS_RADIUS][(int)dx+FOCUS_RADIUS]);
        }
        if(viewportFocus!=null){
            long dx=(long)p.x-viewportFocus.x,dz=(long)p.z-viewportFocus.z;
            if(Math.abs(dx)<=FOCUS_RADIUS&&Math.abs(dz)<=FOCUS_RADIUS)
                viewportCursor=Math.min(viewportCursor,OFFSET_INDEX[(int)dz+FOCUS_RADIUS][(int)dx+FOCUS_RADIUS]);
        }
    }
    /** Scheduling hint only, independent of viewport and capture eligibility. */
    public void focus(Position position){
        owner();if(Objects.equals(focus,position))return;
        focus=position;localCursor=0;
    }
    /** Optional active map-camera center hint while the map UI is open; null when closed. */
    public void viewportFocus(Position position){
        owner();if(Objects.equals(viewportFocus,position))return;
        viewportFocus=position;viewportCursor=0;
    }
    private State radialDue(Position center,boolean viewport){
        if(center==null)return null;
        int idx=viewport?viewportCursor:localCursor;
        int limit=LOCAL_OFFSETS.size();
        while(idx<limit){
            Position offset=LOCAL_OFFSETS.get(idx);
            long x=(long)center.x+offset.x,z=(long)center.z+offset.z;
            if(x>=Integer.MIN_VALUE&&x<=Integer.MAX_VALUE&&z>=Integer.MIN_VALUE&&z<=Integer.MAX_VALUE){
                State s=active.get(new Position((int)x,(int)z));
                if(s!=null&&!s.paused&&s.dirty&&s.ticket==null){
                    if(s.due<=now){
                        if(viewport)viewportCursor=idx;else localCursor=idx;
                        return s;
                    }
                    // A cooling/deferred chunk in an inner ring stays remembered if rewound,
                    // while allowing outer ready chunks to proceed now.
                }
            }
            idx++;
        }
        if(viewport)viewportCursor=limit;else localCursor=limit;
        return null;
    }
    private State localDue(){return radialDue(focus,false);}
    private State viewportDue(){return radialDue(viewportFocus,true);}
    public ActiveChunkScheduler(LoadedCapture factory,long reviewInterval,long retryInterval,int dirtyBurst){
        this.factory=Objects.requireNonNull(factory);
        if(reviewInterval<1||retryInterval<1||dirtyBurst<1)throw new IllegalArgumentException("Intervals");
        this.reviewInterval=reviewInterval;this.retryInterval=retryInterval;this.dirtyBurst=dirtyBurst;
    }
    private void owner(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Active chunk owner");}
    private long next(){return sequence=Math.incrementExact(sequence);}
    private static long plus(long a,long b){return a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}
    public void advance(long tick){owner();if(tick<now)throw new IllegalArgumentException("Tick moved backwards");now=tick;}
    private void removeQueued(State s){if(s.dirty){dirtyQueue.remove(s);mutationQueue.remove(s);}else reviewQueue.remove(s);}
    private void schedule(State s,long due){
        if(s.ticket!=null)throw new IllegalStateException("Reserved");
        if(s.paused)return;
        s.due=due;(s.dirty?dirtyQueue:reviewQueue).add(s);
        if(s.dirty){
            if(s.mutation)mutationQueue.add(s);
            rewindFocus(s.pos);
        }
    }
    /** Same-session verified clean unloads may skip immediate recapture; no persisted trust. */
    public void loadedObserved(int x,int z){owner();Position p=new Position(x,z);if(active.containsKey(p))return;loaded(x,z,!cleanUnloaded.containsKey(p));}
    /** Existing saved chunks can be probed asynchronously for complete cached
     * coverage. New chunks, inactive dirty handoffs and same-session clean
     * reloads never need this optional scheduling hint. */
    public LoadProbe loadedForProbe(int x,int z,boolean newChunk){
        owner();Position p=new Position(x,z);
        if(active.containsKey(p))return null;
        boolean eligible=!newChunk&&!inactive.containsKey(p)&&!cleanUnloaded.containsKey(p);
        loadedObserved(x,z);
        State s=active.get(p);
        if(!eligible||!s.dirty)return null;
        s.cacheProbeEligible=true;
        return new LoadProbe(p,s.revision);
    }
    private State eligibleProbe(LoadProbe probe){
        State s=active.get(probe.position());
        return s!=null&&s.revision==probe.revision()&&s.cacheProbeEligible&&s.dirty
            &&s.ticket==null&&!s.paused&&!s.mutation&&!s.baseline&&s.unavailableFailures==0?s:null;
    }
    /** Remove obsolete optional probes before allocating an IO task. Limit
     * both examined and admitted probes independently to bound tick work. */
    public List<LoadProbe> takeCurrentLoadProbes(Deque<LoadProbe> pending,int maxScan,int maxBatch){
        owner();Objects.requireNonNull(pending);
        if(maxScan<1||maxBatch<1||maxBatch>64)throw new IllegalArgumentException("Probe budget");
        var batch=new ArrayList<LoadProbe>(Math.min(maxBatch,pending.size()));
        for(int i=0;i<maxScan&&batch.size()<maxBatch&&!pending.isEmpty();i++){
            LoadProbe probe=pending.removeFirst();
            if(eligibleProbe(probe)!=null)batch.add(probe);
        }
        return batch;
    }
    /** Coverage is NOT source identity. It only permits bounded delayed full
     * verification; the outstanding review survives unload and shutdown. */
    public boolean deferCachedLoad(LoadProbe probe){
        owner();State s=eligibleProbe(probe);
        if(s==null)return false;
        removeQueued(s);s.dirty=false;s.cacheProbeEligible=false;s.cacheReview=true;pendingCacheReviews++;
        long spread=Math.min(1200,reviewInterval);
        long mix=((long)s.pos.x*0x9E3779B9L)^((long)s.pos.z*0x85EBCA6BL);
        schedule(s,plus(now,1+Math.floorMod(mix,spread)));
        return true;
    }
    private void clearCacheReview(State s){
        if(s.cacheReview){s.cacheReview=false;pendingCacheReviews--;}
    }
    public boolean isActive(int x,int z){owner();return active.containsKey(new Position(x,z));}
    /** needsCapture is true when fresh facts are missing or saved-world identity is not verified. */
    public void loaded(int x,int z,boolean needsCapture){
        owner();Position p=new Position(x,z);
        State existing=active.get(p);
        if(existing!=null){if(needsCapture)changed(x,z);return;}
        cleanUnloaded.remove(p);
        State s=new State(p,next());
        s.dirty=inactive.remove(p)!=null||needsCapture;
        handoffs.remove(p);
        active.put(p,s);
        // Spread clean-load reviews across the interval, not all on one tick.
        long jitter=Math.floorMod((long)p.hashCode(),reviewInterval);
        schedule(s,s.dirty?now:plus(now,plus(1,jitter)));
    }
    /** Known change without a dedicated surface event. No duplicate queued nodes. */
    public void changed(int x,int z){markChanged(x,z,false);}
    /**
     * A normal save is not evidence of a changed surface. For an already clean
     * loaded chunk, retain the existing scheduled review instead of promoting
     * every autosaved chunk into the urgent dirty queue. A possible bypassed
     * mod/biome change must still survive unload/shutdown before that review.
     * In-flight captures and inactive chunks retain conservative invalidation.
     */
    public void savedObserved(int x,int z){
        owner();State s=active.get(new Position(x,z));
        if(s==null||s.ticket!=null){markChanged(x,z,false);return;}
        s.cacheProbeEligible=false;
        // An already queued full capture covers the save. A precise patch
        // does not: preserve its urgency and retain independent full review.
        if(s.dirty&&s.columns==null)return;
        if(s.saveReview)return;
        s.saveReview=true;pendingSaveReviews++;
    }
    private void clearSaveReview(State s){
        if(s.saveReview){s.saveReview=false;pendingSaveReviews--;}
    }
    /** Observed relevant block mutation, unlike conservative periodic save notifications.
     * Give actual changes bounded priority even in a dimension with no players.
     */
    public void surfaceChanged(int x,int z){markChanged(x,z,true);}
    /** A known column in an already captured chunk can be patched independently. */
    public void surfaceChanged(int x,int z,int column){
        if(column<0||column>=256)throw new IllegalArgumentException("Column");
        markChanged(x,z,true,column);
    }
    private void markChanged(int x,int z,boolean mutation){markChanged(x,z,mutation,-1);}
    private void markChanged(int x,int z,boolean mutation,int column){
        owner();Position p=new Position(x,z);State s=active.get(p);
        if(s==null){
            cleanUnloaded.remove(p);
            // An inactive handoff may already be in flight. Keep its revision
            // semantics: a later event must not be acknowledged by an older receipt.
            inactive.put(p,next());return;
        }
        s.cacheProbeEligible=false;
        if(column<0||!s.baseline||s.paused||now>=s.reviewDue){
            s.columns=null;
        }else if(s.dirty){
            if(s.columns!=null)s.columns.set(column);
        }else if(s.ticket==null){
            s.columns=new BitSet(256);s.columns.set(column);
        }
        // If a full periodic capture is in flight, retain full verification.
        if(s.ticket!=null){
            // Invalidate this reservation exactly once; future reservations get
            // a fresh token. No tree surgery while the capture is in flight.
            if(s.revision==s.reservedRevision)s.revision=next();
            s.dirty=true;s.mutation|=mutation;return;
        }
        if(s.paused){
            if(!s.dirty)s.revision=next();
            s.dirty=true;s.mutation|=mutation;return;
        }
        if(s.dirty&&mutation&&s.unavailableFailures>0){
            // A verified live block mutation is evidence the chunk is accessible again.
            // Wake only once; repeated queued changes still coalesce.
            removeQueued(s);s.unavailableFailures=0;s.eligible=now;s.mutation=true;schedule(s,now);return;
        }
        if(s.dirty){
            // Already queued and no snapshot in flight: keep the original
            // eligibility/age instead of repeatedly removing and reinserting it.
            if(mutation&&!s.mutation){s.mutation=true;mutationQueue.add(s);}
            return;
        }
        removeQueued(s);
        s.revision=next();s.dirty=true;s.mutation|=mutation;
        schedule(s,Math.max(now,s.eligible));
    }
    /** Ticket demotion is not an actual unload: keep archive protection and
     * pending revisions, but do not spend capture budget on a known unavailable chunk. */
    public void pause(int x,int z){
        owner();State s=active.get(new Position(x,z));if(s==null||s.paused)return;
        if(s.ticket==null){removeQueued(s);s.columns=null;}
        else{if(s.revision==s.reservedRevision)s.revision=next();s.dirty=true;s.columns=null;}
        s.paused=true;paused++;
    }
    /** Promotion may precede full readiness; the existing bounded retry is the fallback. */
    public void resume(int x,int z){
        owner();State s=active.get(new Position(x,z));if(s==null||!s.paused)return;
        s.paused=false;paused--;s.unavailableFailures=0;s.eligible=now;
        if(s.ticket==null)schedule(s,now);
    }
    public void unloaded(int x,int z){
        owner();Position p=new Position(x,z);State s=active.remove(p);
        if(s==null)return;
        if(s.paused)paused--;
        if(s.ticket==null)removeQueued(s);else reserved--;
        // An unfinished periodic review may have found a bypassed modification.
        if(s.dirty||s.ticket!=null||s.saveReview||s.cacheReview)inactive.put(p,next());
        else{
            cleanUnloaded.put(p,Boolean.TRUE);
            while(cleanUnloaded.size()>CLEAN_LIMIT){var it=cleanUnloaded.keySet().iterator();it.next();it.remove();}
        }
        clearSaveReview(s);clearCacheReview(s);
    }
    /**
     * Shutdown phase, after lifecycle event intake and capture starts have stopped.
     * Preserve dirty and in-flight active work for the saved-world path. The caller
     * must drain durable handoff receipts before disposing this scheduler.
     */
    public void prepareShutdown(){
        owner();
        for(State s:active.values())if(s.dirty||s.ticket!=null||s.saveReview||s.cacheReview)inactive.put(s.pos,next());
        active.clear();dirtyQueue.clear();reviewQueue.clear();mutationQueue.clear();cleanUnloaded.clear();reserved=0;paused=0;pendingSaveReviews=0;pendingCacheReviews=0;
    }
    /** Bounded handoff. The receiver must retain work until the matching saved revision is processed. */
    public int drainInactive(int max,SavedHandoff handoff){
        owner();Objects.requireNonNull(handoff);if(max<0)throw new IllegalArgumentException("Limit");
        int accepted=0;
        var it=inactive.entrySet().iterator();
        while(it.hasNext()&&accepted<max){
            var e=it.next();
            if(!handoff.offer(new InactiveDirty(e.getKey(),e.getValue())))break;
            handoffs.remove(e.getKey());it.remove();accepted++;
        }
        return accepted;
    }
    /** Bounded asynchronous handoff. Do not remove a pending revision merely on queue acceptance.
     *  Rotate examined entries for fairness; a stale receipt cannot clear a newer revision.
     */
    public int drainInactiveAsync(int max,DirtyHandoffQueue queue){
        owner();Objects.requireNonNull(queue);if(max<0)throw new IllegalArgumentException("Limit");
        int examined=Math.min(max,inactive.size()),durable=0;
        for(int i=0;i<examined;i++){
            var it=inactive.entrySet().iterator();var e=it.next();
            Position p=e.getKey();long rev=e.getValue();it.remove();
            Handoff h=handoffs.get(p);
            if(h!=null&&h.receipt.isDone()){
                handoffs.remove(p);
                try{
                    var work=h.receipt.join();
                    if(h.revision==rev&&work.position().equals(p)){durable++;continue;}
                }catch(CompletionException|CancellationException failure){/* retry below */}
                h=null;
            }
            if(h==null){
                var receipt=queue.submit(new InactiveDirty(p,rev));
                if(!receipt.isCompletedExceptionally())handoffs.put(p,new Handoff(rev,receipt));
            }
            inactive.put(p,rev);
        }
        return durable;
    }
    private State due(NavigableSet<State> queue){
        return queue.isEmpty()||queue.first().due>now?null:queue.first();
    }
    @Override public Ticket poll(){
        owner();State urgent=due(dirtyQueue),review=due(reviewQueue);
        State s=review!=null&&(urgent==null||consecutiveDirty>=dirtyBurst)?review:urgent;
        if(s==null)return null;
        if(s.dirty){
            if(viewportFocus!=null){
                // While the map UI is actively open, serve visible/mutated/player-near
                // chunks immediately on 7 of 8 reservations, keeping 1 of 8 for global age fairness.
                if((viewportTurn++&7)!=0){
                    State changed=due(mutationQueue),view=viewportDue(),near=view==null?localDue():null;
                    if(changed!=null&&(preferMutation||(view==null&&near==null)))s=changed;
                    else if(view!=null)s=view;
                    else if(near!=null)s=near;
                    preferMutation=!preferMutation;
                }
            }else{
                // At least every other dirty reservation retains global age order.
                if(preferLocal){
                    State changed=due(mutationQueue),near=localDue();
                    // Half the reservations always keep global age order. On the other
                    // half, alternate observed mutation and player proximity preference.
                    if(changed!=null&&(preferMutation||near==null))s=changed;
                    else if(near!=null)s=near;
                    preferMutation=!preferMutation;
                }
                preferLocal=!preferLocal;
            }
        }
        removeQueued(s);s.cacheProbeEligible=false;
        // Frequent edits must not indefinitely postpone a periodic full check.
        if(s.dirty&&s.columns!=null&&now>=s.reviewDue)s.columns=null;
        if(s.dirty){dirtyStarts++;if(consecutiveDirty<dirtyBurst)consecutiveDirty++;}
        else{reviewStarts++;consecutiveDirty=0;}
        s.ticket=new Ticket(s.pos.x,s.pos.z,next());s.reservedRevision=s.revision;reserved++;
        return s.ticket;
    }
    private State match(Ticket ticket){
        State s=active.get(new Position(ticket.chunkX(),ticket.chunkZ()));
        return s!=null&&ticket.equals(s.ticket)?s:null;
    }
    @Override public boolean current(Ticket ticket){
        owner();State s=match(ticket);return s!=null&&s.revision==s.reservedRevision;
    }
    @Override public BitSet columns(Ticket ticket){
        owner();State s=match(ticket);
        return s==null||s.columns==null?null:(BitSet)s.columns.clone();
    }
    @Override public Capture begin(Ticket ticket){
        owner();State s=match(ticket);
        if(s==null||s.revision!=s.reservedRevision)return null;
        Capture source=factory.begin(ticket);
        if(source==null)return null;
        return new Capture(){
            public boolean valid(){owner();return match(ticket)==s&&s.revision==s.reservedRevision&&source.valid();}
            public RegionPageStore.Entry column(int index){owner();return source.column(index);}
        };
    }
    @Override public void finish(Ticket ticket,Outcome outcome){
        owner();Objects.requireNonNull(outcome);State s=match(ticket);
        if(s==null){staleReceipts++;return;}
        s.ticket=null;reserved--;
        s.dirty=outcome!=Outcome.COMMITTED||s.revision!=s.reservedRevision;
        if(!s.dirty){
            boolean full=s.columns==null;
            s.baseline=true;s.columns=null;s.mutation=false;
            if(full){
                clearSaveReview(s);clearCacheReview(s);
                s.reviewDue=plus(now,reviewInterval);
            }
            // A partial receipt cannot clear an independent full-review
            // obligation or move its original deadline.
        }else if(outcome!=Outcome.COMMITTED)s.columns=null;
        long delay=retryInterval;
        if(outcome==Outcome.UNAVAILABLE){
            // Loaded lifecycle notification may outlive getChunkNow availability
            // during ticket transitions. Preserve dirty work, but back off the
            // non-loading lookup, up to 16 times the normal retry interval.
            int shift=Math.min(s.unavailableFailures,4);
            if(s.unavailableFailures<5)s.unavailableFailures++;
            for(int i=0;i<shift;i++)delay=plus(delay,delay);
        }else s.unavailableFailures=0;
        s.eligible=plus(now,delay);
        schedule(s,s.dirty?s.eligible:s.reviewDue);
    }
    public Metrics metrics(){
        owner();return new Metrics(active.size(),dirtyQueue.size(),reviewQueue.size(),reserved,inactive.size(),dirtyStarts,reviewStarts,staleReceipts,paused,pendingSaveReviews,pendingCacheReviews);
    }
}
