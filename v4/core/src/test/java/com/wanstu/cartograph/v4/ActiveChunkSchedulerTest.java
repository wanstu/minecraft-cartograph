package com.wanstu.cartograph.v4;

import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.CapturePump.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Entry;

public final class ActiveChunkSchedulerTest {
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    public static void main(String[] args){
        var f=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
        var leaf=Entry.leaf(f,80,80,0,100,200,300);
        int[] starts={0};
        var scheduler=new ActiveChunkScheduler(t->{
            starts[0]++;
            return new Capture(){
                public Entry column(int index){return leaf;}
                public boolean valid(){return true;}
            };
        },100,10,2);
        scheduler.loaded(0,0,false);
        scheduler.loaded(-9,4,true);
        scheduler.loaded(2000,-1000,true);
        for(int i=0;i<100000;i++)scheduler.changed(-9,4);
        check(scheduler.metrics().active()==3&&scheduler.metrics().queuedDirty()==2,"coalesced active events");
        var first=scheduler.poll();
        check(first.chunkX()==-9,"dirty first");
        var capture=scheduler.begin(first);
        scheduler.changed(-9,4);
        check(!capture.valid(),"mutation invalidates partial capture");
        scheduler.finish(first,Outcome.RETRY);
        var second=scheduler.poll();
        check(second.chunkX()==2000,"remote loader active");
        scheduler.finish(second,Outcome.COMMITTED);
        check(scheduler.poll()==null,"no tight retry");
        scheduler.advance(10);
        var review=scheduler.poll();
        check(review.chunkX()==0,"review fairness");
        scheduler.finish(review,Outcome.COMMITTED);
        var retry=scheduler.poll();check(retry.chunkX()==-9,"dirty retry");
        scheduler.unloaded(-9,4);
        check(scheduler.metrics().inactivePending()==1,"unload retains pending work");
        scheduler.finish(retry,Outcome.COMMITTED);
        check(scheduler.metrics().inactivePending()==1&&scheduler.metrics().staleReceipts()==1,"stale receipt cannot clear unload");
        check(scheduler.drainInactive(1,d->false)==0&&scheduler.metrics().inactivePending()==1,"handoff backpressure");
        scheduler.loaded(-9,4,false);
        check(scheduler.metrics().inactivePending()==0,"reload inherits dirty");
        var reloaded=scheduler.poll();
        check(reloaded.chunkX()==-9&&!reloaded.equals(retry),"new reservation");
        scheduler.finish(reloaded,Outcome.COMMITTED);
        scheduler.unloaded(-9,4);
        check(scheduler.metrics().inactivePending()==0,"clean unload no recapture");
        scheduler.changed(12345,-12345);
        List<ActiveChunkScheduler.InactiveDirty> handoff=new ArrayList<>();
        check(scheduler.drainInactive(1,d->{handoff.add(d);return true;})==1&&handoff.get(0).position().x()==12345,"saved path");
        check(scheduler.poll()==null,"clean chunks not rescanned each tick");
        scheduler.advance(110);
        check(scheduler.poll()!=null,"periodic fallback");
        // Normal autosaves should not turn an already-captured chunk into urgent
        // work. A bypassed change is still checked by the scheduled review.
        var saveReview=new ActiveChunkScheduler(t->null,100,10,8);
        saveReview.loaded(0,0,true);
        var captured=saveReview.poll();saveReview.finish(captured,Outcome.COMMITTED);
        for(int i=0;i<10000;i++)saveReview.savedObserved(0,0);
        check(saveReview.metrics().queuedDirty()==0&&saveReview.metrics().queuedReview()==1
            &&saveReview.metrics().pendingSaveReviews()==1,"coalesced save review");
        saveReview.advance(99);check(saveReview.poll()==null,"save does not force immediate full recapture");
        saveReview.advance(100);var savedCheck=saveReview.poll();
        check(savedCheck!=null&&saveReview.metrics().reviewStarts()==1,"scheduled save fallback");
        saveReview.finish(savedCheck,Outcome.COMMITTED);
        check(saveReview.metrics().pendingSaveReviews()==0,"successful review clears save suspicion");
        saveReview.savedObserved(0,0);
        saveReview.surfaceChanged(0,0);
        saveReview.advance(110);var changedAfterSave=saveReview.poll();
        check(changedAfterSave!=null&&saveReview.metrics().dirtyStarts()==2,"actual mutation still urgent");
        saveReview.savedObserved(0,0);
        check(!saveReview.current(changedAfterSave),"in-flight save conservatively invalidates");
        saveReview.finish(changedAfterSave,Outcome.COMMITTED);
        check(saveReview.metrics().queuedDirty()==1&&saveReview.metrics().pendingSaveReviews()==1,"stale commit retains suspicion");
        saveReview.advance(120);saveReview.finish(saveReview.poll(),Outcome.COMMITTED);
        check(saveReview.metrics().pendingSaveReviews()==0,"new durable capture clears suspicion");
        // Unreviewed saves must survive unload/shutdown even when the chunk
        // was previously clean; cannot rely on a later active review.
        saveReview.savedObserved(0,0);saveReview.pause(0,0);
        saveReview.unloaded(0,0);
        check(saveReview.metrics().inactivePending()==1&&saveReview.metrics().pendingSaveReviews()==0,"paused save retained on unload");
        saveReview.loadedObserved(0,0);
        check(saveReview.metrics().queuedDirty()==1,"reload inherits unreviewed save");
        saveReview.finish(saveReview.poll(),Outcome.COMMITTED);
        saveReview.savedObserved(0,0);
        saveReview.prepareShutdown();
        check(saveReview.metrics().inactivePending()==1&&saveReview.metrics().pendingSaveReviews()==0,"shutdown preserves unreviewed save");
        saveReview.savedObserved(55,66);
        check(saveReview.metrics().inactivePending()==2,"inactive save retains handoff");
        // Actual capture pump integration: stale durable receipt after mutation must leave newer work.
        var live=new ActiveChunkScheduler(t->new Capture(){
            public Entry column(int i){return leaf;}
            public boolean valid(){return true;}
        },1000,10,8);
        live.loaded(10,20,true);
        List<CompletableFuture<GeographicWorker.WriteResult>> receipts=new ArrayList<>();
        var pump=new CapturePump(live,(x,z,data)->{
            var receipt=new CompletableFuture<GeographicWorker.WriteResult>();receipts.add(receipt);return receipt;
        },1);
        pump.tick(1_000_000_000L,256,1);
        check(receipts.size()==1,"full capture");
        live.changed(10,20);receipts.get(0).complete(GeographicWorker.WriteResult.COMMITTED);
        pump.tick(1_000_000_000L,256,1);
        check(live.metrics().queuedDirty()==1&&receipts.size()==1,"old commit leaves dirty and cooldown");
        live.advance(10);pump.tick(1_000_000_000L,256,1);
        check(receipts.size()==2,"new revision captured");
        receipts.get(1).complete(GeographicWorker.WriteResult.COMMITTED);
        pump.tick(1_000_000_000L,256,1);
        check(live.metrics().queuedReview()==1&&live.metrics().queuedDirty()==0,"durable clean");
        // Rejected old snapshots must never be submitted after mutation or unload/reload.
        for(boolean unload:new boolean[]{false,true}){
            var scheduler2=new ActiveChunkScheduler(t->new Capture(){
                public Entry column(int i){return leaf;}
                public boolean valid(){return true;}
            },1000,10,8);
            scheduler2.loaded(3,4,true);
            List<CompletableFuture<GeographicWorker.WriteResult>> submitted=new ArrayList<>();
            var pump2=new CapturePump(scheduler2,(x,z,data)->{
                var future=new CompletableFuture<GeographicWorker.WriteResult>();submitted.add(future);return future;
            },1);
            pump2.tick(1_000_000_000L,256,1);
            if(unload){scheduler2.unloaded(3,4);scheduler2.loaded(3,4,false);}
            else scheduler2.changed(3,4);
            submitted.getFirst().completeExceptionally(new RejectedExecutionException("queue full"));
            check(pump2.tick(1_000_000_000L,0,0)==0,"receipt-only tick");
            check(submitted.size()==1&&pump2.metrics().outstanding()==0&&scheduler2.metrics().queuedDirty()==1,"obsolete rejected snapshot not retried");
            scheduler2.advance(10);pump2.tick(1_000_000_000L,256,1);
            check(submitted.size()==2,"fresh revision submitted");
            submitted.getLast().complete(GeographicWorker.WriteResult.COMMITTED);
            pump2.tick(1_000_000_000L,0,0);
            check(scheduler2.metrics().queuedDirty()==0&&scheduler2.metrics().queuedReview()==1,"receipt-only durable ack");
        }
        // Remote partial captures must not keep unloaded chunks alive while the IO
        // budget is exhausted. A mutation also invalidates receipt-only work.
        for(boolean unload:new boolean[]{false,true}){
            var scheduler3=new ActiveChunkScheduler(t->new Capture(){
                public Entry column(int i){return leaf;}
                public boolean valid(){return true;}
            },1000,10,8);
            scheduler3.loaded(4000,-4000,true);
            int[] submitted={0};
            var pump3=new CapturePump(scheduler3,(x,z,data)->{
                submitted[0]++;
                return CompletableFuture.completedFuture(GeographicWorker.WriteResult.COMMITTED);
            },1);
            check(pump3.tick(1_000_000_000L,64,1)==64&&pump3.metrics().active()==1,"remote partial capture");
            if(unload){
                scheduler3.unloaded(4000,-4000);
                pump3.chunkUnloaded(4000,-4000);
                check(pump3.metrics().active()==0&&scheduler3.metrics().inactivePending()==1,"immediate release and saved handoff");
            }else scheduler3.surfaceChanged(4000,-4000);
            for(int i=0;i<1000;i++)check(pump3.tick(1_000_000_000L,0,0)==0,"no sampling during pressure");
            check(pump3.metrics().active()==0&&submitted[0]==0&&pump3.metrics().sampledColumns()==64,"no stale partial or IO submission");
            if(unload)scheduler3.loaded(4000,-4000,false);
            scheduler3.advance(10);
            check(pump3.tick(1_000_000_000L,256,1)==256,"fresh capture after pressure");
            pump3.tick(1_000_000_000L,0,0);
            check(submitted[0]==1&&scheduler3.metrics().queuedDirty()==0&&scheduler3.metrics().inactivePending()==0,"fresh receipt converges");
        }
        // Repeated saves/mutations of a queued chunk must preserve its original
        // age; otherwise constantly edited areas can starve behind new discovery.
        var coalesced=new ActiveChunkScheduler(t->null,1000,10,8);
        coalesced.loaded(40,40,true);
        coalesced.advance(1);coalesced.loaded(-40,-40,true);
        for(int i=2;i<100002;i++){coalesced.advance(i);coalesced.changed(40,40);coalesced.surfaceChanged(40,40);}
        var oldestTicket=coalesced.poll();
        check(oldestTicket.chunkX()==40,"queued mutation preserves age");
        check(coalesced.current(oldestTicket),"reservation starts current");
        for(int i=0;i<100000;i++)coalesced.surfaceChanged(40,40);
        check(!coalesced.current(oldestTicket),"repeated mutation invalidates in-flight snapshot");
        coalesced.finish(oldestTicket,Outcome.COMMITTED);
        check(coalesced.metrics().queuedDirty()==2,"stale commit leaves dirty");
        coalesced.advance(100012);
        var otherTicket=coalesced.poll();check(otherTicket.chunkX()==-40,"global discovery remains fair");
        coalesced.finish(otherTicket,Outcome.COMMITTED);
        var freshTicket=coalesced.poll();check(freshTicket.chunkX()==40&&coalesced.current(freshTicket),"fresh revision");
        coalesced.finish(freshTicket,Outcome.COMMITTED);
        check(coalesced.metrics().queuedDirty()==0,"coalesced work converges");
        // First-open priority is independent of viewport, and cannot starve remote active work.
        var focused=new ActiveChunkScheduler(t->null,1000,10,8);
        for(int i=0;i<20;i++)focused.loaded(-100+i,0,true);
        for(int z=-3;z<=3;z++)for(int x=-3;x<=3;x++)focused.loaded(x,z,true);
        focused.focus(new ActiveChunkScheduler.Position(0,0));
        for(int i=0;i<20;i++){
            focused.focus(new ActiveChunkScheduler.Position(0,0));
            var near=focused.poll();
            check(Math.abs(near.chunkX())<=3&&Math.abs(near.chunkZ())<=3,"bounded local priority");
            if(i==0)check(near.chunkX()==0&&near.chunkZ()==0,"player chunk first");
            focused.finish(near,Outcome.COMMITTED);
            var remote=focused.poll();
            check(remote.chunkX()==-100+i,"global age order remains fair");
            focused.finish(remote,Outcome.COMMITTED);
        }
        focused.focus(new ActiveChunkScheduler.Position(Integer.MAX_VALUE,Integer.MAX_VALUE));
        focused.loaded(Integer.MIN_VALUE,Integer.MIN_VALUE,true);
        var global=focused.poll();check(global.chunkX()==Integer.MIN_VALUE,"no coordinate wrap");
        focused.finish(global,Outcome.COMMITTED);
        focused.focus(null);
        while((global=focused.poll())!=null)focused.finish(global,Outcome.COMMITTED);
        check(focused.metrics().queuedDirty()==0&&focused.metrics().queuedReview()==70,"all active work still completed");
        // Cached coordinates must never cache eligibility, or survive focus movement.
        var moving=new ActiveChunkScheduler(t->null,1000,10,8);
        moving.focus(new ActiveChunkScheduler.Position(0,0));
        moving.loaded(0,0,true);moving.loaded(-200,0,true);
        var initial=moving.poll();check(initial.chunkX()==0,"initial focus");
        moving.finish(initial,Outcome.COMMITTED);
        moving.focus(new ActiveChunkScheduler.Position(100,100));
        moving.loaded(100,100,true);moving.loaded(-199,0,true);
        var oldestMoving=moving.poll();check(oldestMoving.chunkX()==-200,"global turn after focus change");
        moving.finish(oldestMoving,Outcome.COMMITTED);
        var moved=moving.poll();check(moved.chunkX()==100&&moved.chunkZ()==100,"new focus keys");
        moving.finish(moved,Outcome.COMMITTED);
        moving.focus(null);
        var remainingMoving=moving.poll();check(remainingMoving.chunkX()==-199,"cleared focus preserves global work");
        moving.finish(remainingMoving,Outcome.COMMITTED);
        // Remote surface mutations must not wait behind every new chunk. Actual
        // mutation priority respects due/cooldown and leaves global discovery fair.
        var remote=new ActiveChunkScheduler(t->null,1000,10,8);
        remote.loaded(2000,2000,true);
        remote.finish(remote.poll(),Outcome.COMMITTED);
        for(int i=0;i<1000;i++)remote.loaded(-1000+i,0,true);
        remote.advance(10);
        for(int i=0;i<10000;i++)remote.surfaceChanged(2000,2000);
        var oldest=remote.poll();check(oldest.chunkX()==-1000,"global fairness");
        remote.finish(oldest,Outcome.COMMITTED);
        var changed=remote.poll();check(changed.chunkX()==2000,"remote mutation ahead of initial capture backlog");
        remote.surfaceChanged(2000,2000);
        remote.finish(changed,Outcome.COMMITTED);
        check(remote.metrics().queuedDirty()==1000,"new mutation remains dirty");
        remote.advance(20);
        oldest=remote.poll();check(oldest.chunkX()==-999,"global fairness after mutation");
        remote.finish(oldest,Outcome.COMMITTED);
        changed=remote.poll();check(changed.chunkX()==2000,"new mutation eligible");
        remote.unloaded(2000,2000);
        remote.finish(changed,Outcome.COMMITTED);
        check(remote.metrics().inactivePending()==1,"unload keeps dirty handoff");
        while((oldest=remote.poll())!=null)remote.finish(oldest,Outcome.COMMITTED);
        check(remote.metrics().queuedDirty()==0,"no duplicate mutation queue node");
        // Lifecycle-active but temporarily unavailable chunks must not spin on
        // non-loading lookups. Keep dirty work, resume on real mutation, and
        // hand off on unload (even during a long backoff).
        boolean[] available={false};int[] lookup={0},writes={0};
        var deferred=new ActiveChunkScheduler(t->{
            lookup[0]++;
            if(!available[0])return null;
            return new Capture(){public Entry column(int i){return leaf;}public boolean valid(){return true;}};
        },12000,20,8);
        deferred.loaded(77,88,true);
        var dp=new CapturePump(deferred,(x,z,a)->{
            writes[0]++;return CompletableFuture.completedFuture(GeographicWorker.WriteResult.COMMITTED);
        },1);
        for(int i=0;i<1200;i++){deferred.advance(i);dp.tick(1_000_000_000L,256,1);}
        check(lookup[0]==7&&dp.metrics().unavailableStarts()==7&&writes[0]==0,"bounded unavailable lookups");
        check(deferred.metrics().queuedDirty()==1,"unavailable remains dirty");
        available[0]=true;deferred.surfaceChanged(77,88);
        check(dp.tick(1_000_000_000L,256,1)==256,"real mutation wakes backed-off chunk");
        dp.tick(1_000_000_000L,0,0);
        check(writes[0]==1&&deferred.metrics().queuedDirty()==0,"wake durable convergence");
        available[0]=false;deferred.loaded(78,88,true);
        dp.tick(1_000_000_000L,256,1);
        deferred.unloaded(78,88);
        check(deferred.metrics().inactivePending()==1,"backed-off unload preserves saved handoff");
        deferred.loaded(78,88,false);available[0]=true;
        check(dp.tick(1_000_000_000L,256,1)==256,"reload does not inherit stale backoff");
        dp.tick(1_000_000_000L,0,0);
        check(writes[0]==2&&deferred.metrics().inactivePending()==0,"reload converges");
        // No mutation or new load event is required for eventual recovery.
        available[0]=false;deferred.loaded(79,88,true);
        dp.tick(1_000_000_000L,256,1);
        deferred.advance(1219);dp.tick(1_000_000_000L,256,1);
        deferred.advance(1259);dp.tick(1_000_000_000L,256,1);
        available[0]=true;
        deferred.advance(1339);
        check(dp.tick(1_000_000_000L,256,1)==256,"normal retry eventually captures accessible chunk");
        dp.tick(1_000_000_000L,0,0);
        check(writes[0]==3&&deferred.metrics().queuedDirty()==0,"no-event recovery converges");
        // Ticket demotion parks live work until promotion or actual unload.
        // The archive gate is kept by the adapter, not by these queue operations.
        int[] parkedLookups={0};var parked=new ActiveChunkScheduler(t->{
            parkedLookups[0]++;
            return new Capture(){public Entry column(int i){return leaf;}public boolean valid(){return true;}};
        },12000,20,8);
        var parkedWrites=new ArrayList<CompletableFuture<GeographicWorker.WriteResult>>();
        var pp=new CapturePump(parked,(x,z,a)->{var future=new CompletableFuture<GeographicWorker.WriteResult>();parkedWrites.add(future);return future;},1);
        parked.loaded(5,6,true);parked.focus(new ActiveChunkScheduler.Position(5,6));
        check(pp.tick(1_000_000_000L,64,1)==64,"demotion partial fixture");
        parked.pause(5,6);pp.chunkUnavailable(5,6);
        check(pp.metrics().active()==0&&parked.metrics().paused()==1,"demotion releases partial");
        for(int i=1;i<=1200;i++){parked.advance(i);parked.changed(5,6);parked.surfaceChanged(5,6);pp.tick(1_000_000_000L,256,1);}
        check(parkedLookups[0]==1&&parked.metrics().queuedDirty()==0&&parked.metrics().inactivePending()==0,"parked work does not poll or hand off early");
        parked.resume(5,6);check(pp.tick(1_000_000_000L,256,1)==256,"promotion restarts capture");
        parked.pause(5,6);parkedWrites.getFirst().complete(GeographicWorker.WriteResult.COMMITTED);
        pp.tick(1_000_000_000L,0,0);
        check(parked.metrics().paused()==1&&parked.metrics().queuedDirty()==0,"late receipt cannot requeue demoted work");
        parked.resume(5,6);check(pp.tick(1_000_000_000L,256,1)==256,"late receipt cannot clear dirty revision");
        parkedWrites.getLast().complete(GeographicWorker.WriteResult.COMMITTED);pp.tick(1_000_000_000L,0,0);
        check(parked.metrics().queuedReview()==1,"promotion converges");
        parked.pause(5,6);parked.pause(5,6);parked.surfaceChanged(5,6);parked.unloaded(5,6);
        check(parked.metrics().paused()==0&&parked.metrics().inactivePending()==1,"actual unload retains dirty work");
        parked.loaded(5,6,false);parked.resume(5,6);
        check(parked.metrics().queuedDirty()==1&&parked.metrics().inactivePending()==0,"reload inherits pending work");
        parked.pause(5,6);parked.prepareShutdown();
        check(parked.metrics().paused()==0&&parked.metrics().inactivePending()==1,"shutdown preserves parked dirty work");
        // Loaded chunk count does not create a per-tick scan or a queue entry per event.
        var large=new ActiveChunkScheduler(t->null,12000,20,8);
        for(int i=0;i<50000;i++)large.loaded(i,0,false);
        for(int i=0;i<100000;i++)check(large.poll()==null,"idle scheduler");
        check(large.metrics().queuedReview()==50000&&large.metrics().reserved()==0,"one review per active chunk");
        for(int i=0;i<50000;i++)large.unloaded(i,0);
        check(large.metrics().active()==0&&large.metrics().queuedReview()==0&&large.metrics().inactivePending()==0,"clean unload frees all active records");
        System.out.println("PASS: active lifecycle, remote loader, 100000 event coalescing, dirty priority/review fairness, stale capture and receipt, unload handoff/backpressure, reload, 50000 active lifecycle and capture pump integration");
    }
}
