package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

/** One bounded IO owner shared across dimensions. No synchronous disk work on caller threads. */
public final class WorldIoService {
    private static final class Dimension{
        final WorldGeography world;final SavedDirtyIndex dirty;final StructureIndex structures;ArchiveReconciler archive;
        Dimension(WorldGeography world,SavedDirtyIndex dirty,StructureIndex structures){this.world=world;this.dirty=dirty;this.structures=structures;}
        void close()throws IOException{try{if(archive!=null)archive.close();}finally{world.cancelCompactions();}}
    }
    private final Path root;
    private final int dimensionLimit;
    private final Map<String,Dimension> dimensions=new LinkedHashMap<>(16,.75f,true);
    private final ThreadPoolExecutor io,archiveDecode,bootstrapWorker;
    private final java.util.concurrent.atomic.AtomicReference<String> bootstrapDimension=new java.util.concurrent.atomic.AtomicReference<>();
    private final Map<String,CompletableFuture<ArchiveProgress>> archiveBursts=new HashMap<>();
    private volatile boolean closing;
    private record ArchiveTurn(ArchiveProgress progress,boolean decoding,CompletableFuture<Void> ready){}
    private final Map<String,LiveArchiveGate> gates=new ConcurrentHashMap<>();
    private final Map<String,PresentationChanges> presentations=new ConcurrentHashMap<>();
    private final Map<String,java.util.concurrent.atomic.AtomicLong> structureRevisions=new ConcurrentHashMap<>();
    public record ArchiveProgress(long decoded,long unchanged,long committed,long deferred,long sourceErrors,boolean discovered,int pending,int waitingActive,String lastSourceError,long protectedConflicts,String lastConflict){}
    private final java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
    private void recordFailure(Throwable error){failure.compareAndSet(null,error);}
    /** First fatal geography error, preserved through subsequent cleanup. */
    public Throwable failureCause(){return failure.get();}
    private volatile Thread ownerThread;
    public WorldIoService(Path root,int dimensionLimit,int queueLimit){
        this.root=Objects.requireNonNull(root);
        if(dimensionLimit<1||queueLimit<1)throw new IllegalArgumentException("IO limits");
        this.dimensionLimit=dimensionLimit;
        bootstrapWorker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(1),r->{
            Thread t=new Thread(r,"cartograph-v4-shard-bootstrap");t.setDaemon(true);t.setPriority(Thread.NORM_PRIORITY-1);return t;
        });
        archiveDecode=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(Math.max(2,dimensionLimit*2)),r->{
            Thread t=new Thread(r,"cartograph-v4-archive-decode");t.setDaemon(true);t.setPriority(Thread.NORM_PRIORITY-1);return t;
        });
        io=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(queueLimit),r->{
            Thread t=new Thread(()->{try{r.run();}finally{
                finishGracefulIo(()->{
                    for(Dimension d:dimensions.values())try{d.close();}catch(IOException e){recordFailure(e);}
                    dimensions.clear();archiveDecode.shutdown();bootstrapWorker.shutdown();
                });
            }},"cartograph-v4-world-io");t.setDaemon(true);t.setPriority(Thread.NORM_PRIORITY-1);ownerThread=t;return t;
        });
    }
    /** Executor.shutdown may interrupt an idle worker. After its run loop exits,
     * that signal must not abort the final interruptible file-channel force.
     * This owner only uses graceful shutdown, never shutdownNow.
     */
    static void finishGracefulIo(Runnable cleanup){
        boolean interrupted=Thread.interrupted();
        try{cleanup.run();}
        finally{if(interrupted)Thread.currentThread().interrupt();}
    }
    private static String directory(String dimension){
        if(!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("Dimension key");
        return java.util.HexFormat.of().formatHex(dimension.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private Dimension open(String key)throws IOException{
        Dimension d=dimensions.get(key);if(d!=null)return d;
        if(dimensions.size()>=dimensionLimit){
            var it=dimensions.values().iterator();it.next().close();it.remove();
        }
        Path path=root.resolve(directory(key));
        d=new Dimension(new WorldGeography(path,4,32,8L*1024*1024,8L*1024*1024,presentationChanges(key)),new SavedDirtyIndex(path),new StructureIndex(path.resolve("structures-v2")));
        dimensions.put(key,d);return d;
    }
    private <T> CompletableFuture<T> submit(Callable<T> operation){
        var result=new CompletableFuture<T>();
        try{
            io.execute(()->{
                if(failureCause()!=null){result.completeExceptionally(new IOException("World IO failed",failureCause()));return;}
                try{result.complete(operation.call());}
                catch(IOException e){recordFailure(e);result.completeExceptionally(e);}
                catch(Exception e){result.completeExceptionally(e);}
            });
        }catch(RejectedExecutionException e){result.completeExceptionally(e);}
        return result;
    }
    public LiveArchiveGate gate(String dimension){directory(dimension);return gates.computeIfAbsent(dimension,k->new LiveArchiveGate());}
    public CompletableFuture<GeographicWorker.WriteResult> write(String dimension,int x,int z,Entry[] columns){
        return write(dimension,x,z,columns,null);
    }
    public CompletableFuture<GeographicWorker.WriteResult> write(String dimension,int x,int z,Entry[] columns,List<StructureIndex.Start> starts){
        String key=Objects.requireNonNull(dimension);directory(key);
        List<StructureIndex.Start> facts=starts==null?null:List.copyOf(starts);
        var snapshot=new DiskGeographicPyramid.ChunkSnapshot(x,z,columns);
        return submit(()->{
            var world=open(key).world;var id=RegionShard.Id.ofChunk(x,z);
            world.ensureShard(id);
            world.updateChunks(id,List.of(snapshot));
            gate(key).committed(x,z);
            if(facts!=null)try{if(open(key).structures.replace(x,z,facts))structureCounter(key).incrementAndGet();}
            catch(IOException ex){throw new java.io.UncheckedIOException(ex);}
            return GeographicWorker.WriteResult.COMMITTED;
        });
    }
    public PresentationChanges presentationChanges(String dimension){
        directory(dimension);return presentations.computeIfAbsent(dimension,k->new PresentationChanges());
    }
    public CompletableFuture<MapRaster> raster(String dimension,Key key){
        directory(dimension);Objects.requireNonNull(key);
        return submit(()->MapRaster.build(open(dimension).world.read(key)));
    }
    public CompletableFuture<WorldGeography.RenderPage> read(String dimension,Key key){
        directory(dimension);Objects.requireNonNull(key);
        return submit(()->open(dimension).world.read(key));
    }
    public CompletableFuture<Integer> handoff(String dimension,DirtyHandoffQueue queue){
        directory(dimension);Objects.requireNonNull(queue);
        return submit(()->queue.drain(open(dimension).dirty,256));
    }
    public CompletableFuture<ArchiveProgress> archiveStep(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,int max){
        directory(dimension);Objects.requireNonNull(regions);Objects.requireNonNull(mapper);
        return archiveTurn(dimension,regions,minY,height,mapper,max).thenApply(ArchiveTurn::progress);
    }
    private CompletableFuture<ArchiveTurn> archiveTurn(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,int max){
        return submit(()->{
            var d=open(dimension);
            if(d.archive==null)d.archive=new ArchiveReconciler(regions,root.resolve(directory(dimension)).resolve("source-structures-v2"),minY,height,mapper,d.structures,()->structureCounter(dimension).incrementAndGet());
            if(dimension.equals(bootstrapDimension.get()))throw new RejectedExecutionException("Cold shard bootstrap active");
            var p=d.archive.stepAsync(d.world,d.dirty,gate(dimension),max,archiveDecode);
            var result=new ArchiveProgress(p.decoded(),p.unchanged(),p.committed(),p.deferred(),p.sourceErrors(),p.discovered(),p.pending(),p.waitingActive(),p.lastSourceError(),p.protectedConflicts(),p.lastConflict());
            return new ArchiveTurn(result,d.archive.decodePending(),d.archive.decodeReady());
        });
    }
    /** One bounded background burst per dimension. Decode completion, not a server
     * tick, schedules each next turn at the tail of the shared IO queue.
     * The caller still chooses admission and pressure-dependent batch size. */
    public CompletableFuture<ArchiveProgress> archiveBurst(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,int max){
        directory(dimension);Objects.requireNonNull(regions);Objects.requireNonNull(mapper);
        if(max<1||max>32)throw new IllegalArgumentException("Archive budget");
        CompletableFuture<ArchiveProgress> result;
        synchronized(archiveBursts){
            if(closing)return CompletableFuture.failedFuture(new RejectedExecutionException("World IO closing"));
            var existing=archiveBursts.get(dimension);if(existing!=null)return existing;
            if(archiveBursts.size()>=dimensionLimit)return CompletableFuture.failedFuture(new RejectedExecutionException("Archive burst capacity"));
            result=new CompletableFuture<>();archiveBursts.put(dimension,result);
        }
        result.whenComplete((v,e)->{synchronized(archiveBursts){archiveBursts.remove(dimension,result);}});
        // Keep the high-pressure burst shorter. Time limit bounds admission of
        // further turns, not the duration of an individual durable commit.
        int turns=max>=32?32:max>=16?16:8;
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(200);
        continueArchive(dimension,regions,minY,height,mapper,max,turns,deadline,null,result);
        return result;
    }
    private void continueArchive(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,int max,int remaining,long deadline,
            ArchiveProgress previous,CompletableFuture<ArchiveProgress> result){
        if(result.isDone())return;
        if(closing){result.completeExceptionally(new RejectedExecutionException("World IO closing"));return;}
        if(previous!=null&&(remaining<=0||System.nanoTime()>=deadline||queued()>(max>=32?8:max>=16?2:0))){
            result.complete(previous);return;
        }
        archiveTurn(dimension,regions,minY,height,mapper,max).whenComplete((turn,error)->{
            if(error!=null){result.completeExceptionally(error);return;}
            if(result.isDone())return;
            var p=turn.progress();
            boolean advanced=previous==null||p.committed()>previous.committed()||p.unchanged()>previous.unchanged();
            boolean sourceError=previous!=null&&p.sourceErrors()>previous.sourceErrors();
            if(!turn.decoding()&&(p.discovered()&&(p.pending()<=p.waitingActive()||!advanced)||sourceError&&!advanced)){
                result.complete(p);return;
            }
            // No polling thread and no busy wait. Every continuation re-enters
            // at the FIFO tail, allowing live captures and map reads between turns.
            turn.ready().whenComplete((v,ignored)->continueArchive(dimension,regions,minY,height,mapper,max,remaining-1,deadline,p,result));
        });
    }
    /** Explicit cold-shard fast path. One builder per world service; the worker
     * receives only disk paths, immutable bounds, a thread-safe mapper and gate.
     * Normal archive discovery remains the fallback, including after a conflict. */
    public CompletableFuture<Integer> bootstrapShard(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,RegionShard.Id id){
        directory(dimension);Objects.requireNonNull(regions);Objects.requireNonNull(mapper);Objects.requireNonNull(id);
        if(closing||!bootstrapDimension.compareAndSet(null,dimension))return CompletableFuture.completedFuture(0);
        var result=new CompletableFuture<Integer>();
        submit(()->{
            var d=open(dimension);
            if(d.world.hasShard(id)||(d.archive!=null&&d.archive.decodePending()))return null;
            if(d.archive==null)d.archive=new ArchiveReconciler(regions,root.resolve(directory(dimension)).resolve("source-structures-v2"),minY,height,mapper,d.structures,()->structureCounter(dimension).incrementAndGet());
            return d;
        }).whenComplete((d,admissionError)->{
            if(admissionError!=null){bootstrapDimension.compareAndSet(dimension,null);result.completeExceptionally(admissionError);return;}
            if(d==null||closing){bootstrapDimension.compareAndSet(dimension,null);result.complete(0);return;}
            try{
                bootstrapWorker.execute(()->{
                    LiveShardBootstrap stage;
                    try{stage=LiveShardBootstrap.build(regions,root.resolve(directory(dimension)),id,minY,height,mapper,gate(dimension));}
                    catch(IOException|RuntimeException|Error ex){bootstrapDimension.compareAndSet(dimension,null);result.completeExceptionally(ex);return;}
                    submit(()->{
                        if(closing||dimensions.get(dimension)!=d)return 0;
                        return d.archive.publishBootstrap(d.world,stage);
                    }).whenComplete((count,error)->{
                        Throwable failure=error;
                        try{stage.close();}catch(IOException ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}
                        bootstrapDimension.compareAndSet(dimension,null);
                        if(failure!=null)result.completeExceptionally(failure);else result.complete(count);
                    });
                });
            }catch(RejectedExecutionException ex){bootstrapDimension.compareAndSet(dimension,null);result.completeExceptionally(ex);}
        });
        return result;
    }
    public CompletableFuture<Integer> pendingDirty(String dimension){
        directory(dimension);return submit(()->open(dimension).dirty.size());
    }
    private java.util.concurrent.atomic.AtomicLong structureCounter(String dimension){
        directory(dimension);return structureRevisions.computeIfAbsent(dimension,k->new java.util.concurrent.atomic.AtomicLong());
    }
    public long structureRevision(String dimension){return structureCounter(dimension).get();}
    public CompletableFuture<StructureIndex.Result> structures(String dimension,StructureIndex.Bounds bounds){
        return structures(dimension,bounds,StructureCatalog.ALL_CATEGORIES);
    }
    public CompletableFuture<StructureIndex.Result> structures(String dimension,StructureIndex.Bounds bounds,int categories){
        directory(dimension);Objects.requireNonNull(bounds);
        return submit(()->{try{return open(dimension).structures.query(bounds,categories);}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
    }
    private MarkerStore markerStore(String dimension){return new MarkerStore(root.resolve(directory(dimension)).resolve("markers.cv4"));}
    public CompletableFuture<MarkerStore.Snapshot> markers(String dimension){
        directory(dimension);
        return submit(()->{try{return markerStore(dimension).read();}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
    }
    public CompletableFuture<MarkerStore.Snapshot> changeMarker(String dimension,long expected,MarkerStore.Change change){
        directory(dimension);Objects.requireNonNull(change);
        return submit(()->{try{return markerStore(dimension).apply(expected,change);}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
    }
    private NamedRegionStore regionStore(String dimension){return new NamedRegionStore(root.resolve(directory(dimension)).resolve("named-regions.cv4"));}
    public CompletableFuture<NamedRegionStore.Snapshot> namedRegions(String dimension){
        directory(dimension);return submit(()->{try{return regionStore(dimension).read();}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
    }
    public CompletableFuture<NamedRegionStore.Snapshot> changeRegion(String dimension,long expected,NamedRegionStore.Change change){
        directory(dimension);Objects.requireNonNull(change);
        return submit(()->{try{return regionStore(dimension).apply(expected,change);}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
    }
    /** Best-effort low-priority maintenance. A busy queue never initiates compaction. */
    public CompletableFuture<RegionPageStore.Compaction> compactResident(String dimension){
        directory(dimension);
        return submit(()->{
            var d=dimensions.get(dimension);
            if(d==null||!io.getQueue().isEmpty())return new RegionPageStore.Compaction(0,0,0,false);
            // Maintenance failure (disk full, unsupported atomic move) is reported without
            // treating an otherwise readable original log as a failed geographic write.
            try{return d.world.compactResident(8L*1024*1024,256L*1024*1024);}
            catch(IOException e){throw new java.io.UncheckedIOException(e);}
        });
    }
    public int queued(){return io.getQueue().size();}
    public boolean failed(){return failureCause()!=null;}
    /** Call only at world stop, not normal ticks. Existing queued IO is drained. */
    public boolean close(long timeout,TimeUnit unit)throws InterruptedException{
        long end=System.nanoTime()+unit.toNanos(timeout);
        List<CompletableFuture<ArchiveProgress>> stopping;
        synchronized(archiveBursts){closing=true;stopping=List.copyOf(archiveBursts.values());}
        for(var burst:stopping)burst.completeExceptionally(new RejectedExecutionException("World IO closing"));
        io.shutdown();
        if(!io.awaitTermination(timeout,unit))return false;
        Thread t=ownerThread;
        if(t!=null&&t.isAlive()){
            long left=end-System.nanoTime();if(left<=0)return false;
            TimeUnit.NANOSECONDS.timedJoin(t,left);
        }
        archiveDecode.shutdown();bootstrapWorker.shutdown();
        long remaining=end-System.nanoTime();
        if(remaining<=0||!archiveDecode.awaitTermination(remaining,TimeUnit.NANOSECONDS))return false;
        remaining=end-System.nanoTime();
        if(remaining<=0||!bootstrapWorker.awaitTermination(remaining,TimeUnit.NANOSECONDS))return false;
        return (t==null||!t.isAlive())&&!failed();
    }
}
