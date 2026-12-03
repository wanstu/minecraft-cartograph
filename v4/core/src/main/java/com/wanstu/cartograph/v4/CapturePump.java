package com.wanstu.cartograph.v4;

import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.Entry;

/**
 * Tick-owned capture pump, independent of map UI and viewport.
 * Source owns the dirty/discovery index and must only acknowledge the matching revision.
 * Its poll/begin/read methods must not load a Minecraft chunk or perform blocking disk IO.
 */
public final class CapturePump {
    public record Ticket(int chunkX,int chunkZ,long revision) {}
    public enum Outcome { COMMITTED, RETRY, UNAVAILABLE }
    public interface Source {
        /** Return a bounded amount of work; reserve the ticket until finish. */
        Ticket poll();
        /** Null means not currently available. Source must arrange a later retry/saved-chunk path. */
        Capture begin(Ticket ticket);
        /** Rejected submissions may retry only while the original reservation is current. */
        default boolean current(Ticket ticket){return true;}
        /** Null is a full capture; a mask is a precise subset of a verified baseline. */
        default BitSet columns(Ticket ticket){return null;}
        /** RETRY is not completion; requeue without a tight retry loop. */
        void finish(Ticket ticket,Outcome outcome);
    }
    public interface Capture {
        /** May return null for an observed unknown column. Must be a bounded operation. */
        Entry column(int index);
        boolean valid();
    }
    @FunctionalInterface public interface Sink {
        CompletableFuture<GeographicWorker.WriteResult> submit(int x,int z,Entry[] columns);
    }
    @FunctionalInterface public interface PatchSink {
        CompletableFuture<GeographicWorker.WriteResult> submit(int x,int z,Entry[] columns,BitSet mask);
    }
    public record Item(int x,int z,Entry[] columns,BitSet mask) {}
    @FunctionalInterface public interface BatchSink {
        CompletableFuture<GeographicWorker.WriteResult> submit(List<Item> batch);
    }
    public record Metrics(long sampledColumns,long committed,long retries,int active,int outstanding,long unavailableStarts) {}
    private static final class Task {
        final Ticket ticket;
        Capture capture;
        final Entry[] columns=new Entry[256];
        final BitSet mask;
        int next;
        CompletableFuture<GeographicWorker.WriteResult> receipt;
        Task(Ticket ticket,Capture capture,BitSet mask){
            this.ticket=ticket;this.capture=capture;
            this.mask=mask==null?null:(BitSet)mask.clone();
            if(this.mask!=null&&(this.mask.isEmpty()||this.mask.length()>256))throw new IllegalArgumentException("Capture mask");
            next=this.mask==null?0:this.mask.nextSetBit(0);
        }
        void advance(){next=mask==null?next+1:mask.nextSetBit(next+1);}
        boolean complete(){return next<0||next==256;}
    }
    private final Source source;
    private final PatchSink sink;
    private final BatchSink batchSink;
    private final int maxOutstanding;
    private final ArrayDeque<Task> outstanding=new ArrayDeque<>();
    private final Thread owner=Thread.currentThread();
    private Task active;
    private long sampled,committed,retries,unavailableStarts;

    public CapturePump(Source source,Sink sink,int maxOutstanding){
        this(source,fullSink(sink),maxOutstanding);
    }
    private static PatchSink fullSink(Sink sink){
        Objects.requireNonNull(sink);
        return (x,z,data,mask)->{
            if(mask!=null)throw new IllegalArgumentException("Sink does not support partial captures");
            return sink.submit(x,z,data);
        };
    }
    public CapturePump(Source source,PatchSink sink,int maxOutstanding){
        this.source=Objects.requireNonNull(source);this.sink=Objects.requireNonNull(sink);this.batchSink=null;
        if(maxOutstanding<1)throw new IllegalArgumentException("outstanding");
        this.maxOutstanding=maxOutstanding;
    }
    public CapturePump(Source source,BatchSink batchSink,int maxOutstanding){
        this.source=Objects.requireNonNull(source);this.sink=null;this.batchSink=Objects.requireNonNull(batchSink);
        if(maxOutstanding<1)throw new IllegalArgumentException("outstanding");
        this.maxOutstanding=maxOutstanding;
    }
    private void checkOwner(){if(Thread.currentThread()!=owner)throw new IllegalStateException("capture owner thread");}
    public Metrics metrics(){checkOwner();return new Metrics(sampled,committed,retries,active==null?0:1,outstanding.size(),unavailableStarts);}
    private void finish(Ticket ticket,Outcome outcome){
        source.finish(ticket,outcome);
        if(outcome==Outcome.COMMITTED)committed++;else{retries++;if(outcome==Outcome.UNAVAILABLE)unavailableStarts++;}
    }
    private void submitBatch(List<Task> tasks,boolean alreadyOutstanding){
        if(tasks.isEmpty())return;
        List<Item> items=new ArrayList<>(tasks.size());
        for(Task t:tasks)items.add(new Item(t.ticket.chunkX,t.ticket.chunkZ,t.columns,t.mask));
        try{
            var receipt=Objects.requireNonNull(batchSink.submit(items));
            for(Task t:tasks){t.receipt=receipt;if(!alreadyOutstanding)outstanding.add(t);}
        }catch(RuntimeException failure){
            for(Task t:tasks){if(alreadyOutstanding)outstanding.remove(t);finish(t.ticket,Outcome.RETRY);}
        }
    }
    /** Hard work-count cap and cooperative time cap (one source operation may overrun). */
    public int tick(long budgetNanos,int maxColumns,int maxStarts){
        checkOwner();
        if(budgetNanos<=0||maxColumns<0||maxStarts<0)throw new IllegalArgumentException("tick budget");
        long started=System.nanoTime();
        // A receipt-only tick must also release obsolete partial captures.
        // current() checks the reservation without loading or reading a chunk.
        if(active!=null&&!source.current(active.ticket))abandonPartial();
        int columns=0,starts=0;
        List<Task> rejectedBatch=null;
        // Poll only bounded in-flight receipts; no blocking wait on the server thread.
        var it=outstanding.iterator();
        while(it.hasNext()&&System.nanoTime()-started<budgetNanos){
            Task t=it.next();if(!t.receipt.isDone())continue;
            Outcome result;
            try{result=t.receipt.join()==GeographicWorker.WriteResult.COMMITTED?Outcome.COMMITTED:Outcome.RETRY;}
            catch(CompletionException e){
                if(e.getCause() instanceof RejectedExecutionException){
                    // Do not submit old columns after a mutation or an unload/reload.
                    if(!source.current(t.ticket)){it.remove();finish(t.ticket,Outcome.RETRY);continue;}
                    if(maxStarts==0)continue; // receipt-only mode does not add IO work
                    if(batchSink!=null){
                        if(rejectedBatch==null)rejectedBatch=new ArrayList<>();
                        rejectedBatch.add(t);
                        continue;
                    }
                    // Keep the captured columns, retry submission only once per tick.
                    try{t.receipt=Objects.requireNonNull(sink.submit(t.ticket.chunkX,t.ticket.chunkZ,t.columns,t.mask));}
                    catch(RuntimeException failure){it.remove();finish(t.ticket,Outcome.RETRY);}
                    continue;
                }
                result=Outcome.RETRY;
            }catch(CancellationException e){result=Outcome.RETRY;}
            it.remove();finish(t.ticket,result);
        }
        if(rejectedBatch!=null)submitBatch(rejectedBatch,true);
        List<Task> readyBatch=batchSink!=null?new ArrayList<>():null;
        Task checked=null;
        while(columns<maxColumns&&System.nanoTime()-started<budgetNanos){
            int pendingCount=outstanding.size()+(readyBatch==null?0:readyBatch.size());
            if(pendingCount>=maxOutstanding)break;
            if(active==null){
                if(starts>=maxStarts)break;
                Ticket ticket=source.poll();if(ticket==null)break;
                starts++;
                Capture capture;
                try{capture=source.begin(ticket);}catch(RuntimeException e){finish(ticket,Outcome.RETRY);continue;}
                if(capture==null){finish(ticket,Outcome.UNAVAILABLE);continue;}
                try{active=new Task(ticket,capture,source.columns(ticket));}
                catch(RuntimeException e){finish(ticket,Outcome.RETRY);continue;}
            }
            Task t=active;
            try{
                if(checked!=t){
                    if(!t.capture.valid()){active=null;finish(t.ticket,Outcome.RETRY);continue;}
                    checked=t;
                }
                t.columns[t.next]=t.capture.column(t.next);
                t.advance();sampled++;columns++;
                if(t.complete()){
                    active=null;
                    if(!t.capture.valid()){finish(t.ticket,Outcome.RETRY);continue;}
                    t.capture=null; // never retain a loaded chunk while waiting for disk
                    if(readyBatch!=null)readyBatch.add(t);
                    else{
                        t.receipt=Objects.requireNonNull(sink.submit(t.ticket.chunkX,t.ticket.chunkZ,t.columns,t.mask));
                        outstanding.add(t);
                    }
                }
            }catch(RuntimeException e){active=null;finish(t.ticket,Outcome.RETRY);}
        }
        if(readyBatch!=null&&!readyBatch.isEmpty())submitBatch(readyBatch,false);
        return columns;
    }
    /** Release the chunk reference immediately on an observed unload, even under IO pressure.
     * The scheduler must process the unload first, preserving its durable handoff.
     */
    public void chunkUnloaded(int x,int z){chunkUnavailable(x,z);}
    /** Drop partial work after the scheduler invalidates a demoted reservation. */
    public void chunkUnavailable(int x,int z){
        checkOwner();
        if(active!=null&&active.ticket.chunkX()==x&&active.ticket.chunkZ()==z)abandonPartial();
    }
    /** Stop sampling on unload; completed captures already submitted stay with the worker. */
    public void abandonPartial(){
        checkOwner();if(active!=null){finish(active.ticket,Outcome.RETRY);active=null;}
    }
}
