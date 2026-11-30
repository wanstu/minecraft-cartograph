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
        final ColdShardCursor cold=new ColdShardCursor();int autoTurns;
        final SourceFingerprints fingerprints;
        Dimension(WorldGeography world,SavedDirtyIndex dirty,StructureIndex structures,SourceFingerprints fingerprints){
            this.world=world;this.dirty=dirty;this.structures=structures;this.fingerprints=fingerprints;
        }
        void close()throws IOException{
            try{if(archive!=null)archive.close();else fingerprints.flush();}
            finally{try{cold.close();}finally{world.cancelCompactions();}}
        }
    }
    private final Path root;
    private final int dimensionLimit;
    private final long archiveBurstNanos;
    private final Map<String,Dimension> dimensions=new LinkedHashMap<>(16,.75f,true);
    // Owner-confined session history: do not sweep a dimension again after eviction,
    // because a private bootstrap worker may still be finishing its cancelled stage.
    private final Set<String> stageSwept=new HashSet<>();
    private final ThreadPoolExecutor io,archiveDecode,bootstrapWorker,rasterWorker;
    private final java.util.function.Function<WorldGeography.RenderPage,MapRaster> rasterBuilder;
    private final java.util.concurrent.atomic.AtomicReference<String> bootstrapDimension=new java.util.concurrent.atomic.AtomicReference<>();
    private final Map<String,CompletableFuture<ArchiveProgress>> archiveBursts=new HashMap<>();
    private volatile boolean closing;
    private volatile int archivePressure;
    public void archivePressure(int level){if(level<0||level>2)throw new IllegalArgumentException("Archive pressure");archivePressure=level;}
    private record BootstrapAdmission(Dimension dimension,List<RegionShard.Id> ids){}
    private record ArchiveTurn(ArchiveProgress progress,boolean decoding,CompletableFuture<Void> ready){}
    private final Map<String,LiveArchiveGate> gates=new ConcurrentHashMap<>();
    private final Map<String,PresentationChanges> presentations=new ConcurrentHashMap<>();
    private final Map<String,java.util.concurrent.atomic.AtomicLong> structureRevisions=new ConcurrentHashMap<>();
    public record ArchiveProgress(long decoded,long unchanged,long committed,long deferred,long sourceErrors,boolean discovered,int pending,int waitingActive,String lastSourceError,long protectedConflicts,String lastConflict,long sourceChanges,int waitingProto,long protoDecoded,long protoReused){}
    /** Exact cache hits plus optional probes deferred only by this batch's IO budgets. */
    public record CachedLoadResult(List<ActiveChunkScheduler.LoadProbe> matches,
                                   List<ActiveChunkScheduler.LoadProbe> deferred){
        public CachedLoadResult{matches=List.copyOf(matches);deferred=List.copyOf(deferred);}
    }
    private final java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
    private void recordFailure(Throwable error){failure.compareAndSet(null,error);}
    /** First fatal geography error, preserved through subsequent cleanup. */
    public Throwable failureCause(){return failure.get();}
    private volatile Thread ownerThread;
    // Executor termination is signalled from inside its last worker, before
    // that Java thread actually exits. Track worker identities for bounded joins.
    private final List<Thread> backgroundThreads=new ArrayList<>();
    private Thread backgroundThread(Runnable task,String name){
        Thread t=new Thread(task,name);t.setDaemon(true);t.setPriority(Thread.NORM_PRIORITY-1);
        synchronized(backgroundThreads){
            backgroundThreads.removeIf(old->old.getState()==Thread.State.TERMINATED);
            backgroundThreads.add(t);
        }
        return t;
    }
    private boolean joinBackground(long deadline)throws InterruptedException{
        List<Thread> threads;
        synchronized(backgroundThreads){threads=List.copyOf(backgroundThreads);}
        for(Thread t:threads){
            if(t.isAlive()){
                long remaining=deadline-System.nanoTime();if(remaining<=0)return false;
                TimeUnit.NANOSECONDS.timedJoin(t,remaining);
                if(t.isAlive())return false;
            }
        }
        return true;
    }
    public WorldIoService(Path root,int dimensionLimit,int queueLimit){
        this(root,dimensionLimit,queueLimit,TimeUnit.MILLISECONDS.toNanos(200));
    }
    // Injected deadline for deterministic scheduling tests, not a game setting.
    WorldIoService(Path root,int dimensionLimit,int queueLimit,long archiveBurstNanos){
        this(root,dimensionLimit,queueLimit,archiveBurstNanos,MapRaster::build);
    }
    WorldIoService(Path root,int dimensionLimit,int queueLimit,long archiveBurstNanos,
                   java.util.function.Function<WorldGeography.RenderPage,MapRaster> rasterBuilder){
        this.rasterBuilder=Objects.requireNonNull(rasterBuilder);
        if(archiveBurstNanos<=0)throw new IllegalArgumentException("Archive burst deadline");
        this.archiveBurstNanos=archiveBurstNanos;
        this.root=Objects.requireNonNull(root);
        if(dimensionLimit<1||queueLimit<1)throw new IllegalArgumentException("IO limits");
        this.dimensionLimit=dimensionLimit;
        bootstrapWorker=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(2),r->{
            return backgroundThread(r,"cartograph-v4-shard-bootstrap");
        });
        archiveDecode=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(Math.max(2,dimensionLimit*2)),r->{
            return backgroundThread(r,"cartograph-v4-archive-decode");
        });
        rasterWorker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(4),
            r->backgroundThread(r,"cartograph-v4-raster"));
        io=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(queueLimit),r->{
            Thread t=new Thread(()->{try{r.run();}finally{
                finishGracefulIo(()->{
                    for(Dimension d:dimensions.values())try{d.close();}catch(IOException e){recordFailure(e);}
                    dimensions.clear();archiveDecode.shutdown();bootstrapWorker.shutdown();rasterWorker.shutdown();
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
        if(stageSwept.add(key))FreshRegionBuilder.sweepAbandonedStages(path);
        d=new Dimension(new WorldGeography(path,4,32,8L*1024*1024,8L*1024*1024,presentationChanges(key)),new SavedDirtyIndex(path),new StructureIndex(path.resolve("structures-v2")),new SourceFingerprints(path.resolve("source-structures-v2")));
        dimensions.put(key,d);return d;
    }
    private <T> CompletableFuture<T> submit(Callable<T> operation){
        return submit(operation,false);
    }
    /** Only presentation reads may be dropped before execution. Never interrupt
     * the geography owner or cancel a durable write/handoff. */
    <T> CompletableFuture<T> submitRead(Callable<T> operation){
        return submit(operation,true);
    }
    private <T> CompletableFuture<T> submit(Callable<T> operation,boolean cancellableRead){
        var result=new CompletableFuture<T>();
        Runnable task=()->{
                if(cancellableRead&&result.isCancelled())return;
                if(failureCause()!=null){result.completeExceptionally(new IOException("World IO failed",failureCause()));return;}
                try{result.complete(operation.call());}
                catch(IOException e){recordFailure(e);result.completeExceptionally(e);}
                catch(Exception e){result.completeExceptionally(e);}
        };
        if(cancellableRead)result.whenComplete((value,error)->{if(result.isCancelled())io.remove(task);});
        try{io.execute(task);}
        catch(RejectedExecutionException e){result.completeExceptionally(e);}
        return result;
    }
    /** Exact cross-session reuse hint. Complete map coverage alone is not
     * evidence that the saved chunk still matches it: require the current
     * compressed Anvil payload hash AND the exact durable leaf-page revision
     * recorded only after a successful archive/live reconciliation. Any
     * missing, corrupt, dirty, incomplete or changing source falls back to capture. */
    public CompletableFuture<CachedLoadResult> cachedLoadSources(
            String dimension,Path regions,List<ActiveChunkScheduler.LoadProbe> probes){
        directory(dimension);Objects.requireNonNull(regions);
        if(probes.size()>64)throw new IllegalArgumentException("Probe batch");
        List<ActiveChunkScheduler.LoadProbe> batch=List.copyOf(probes);
        return submitRead(()->{
            var d=open(dimension);
            var ordered=new ArrayList<>(batch);
            ordered.sort(Comparator.comparingInt((ActiveChunkScheduler.LoadProbe p)->Math.floorDiv(p.position().x(),32))
                .thenComparingInt(p->Math.floorDiv(p.position().z(),32))
                .thenComparingInt(p->Math.floorDiv(p.position().x(),2))
                .thenComparingInt(p->Math.floorDiv(p.position().z(),2)));
            record RegionRead(AnvilRegionReader reader,List<ActiveChunkScheduler.LoadProbe> matches){}
            Map<Path,RegionRead> readers=new LinkedHashMap<>();
            Set<Path> invalid=new HashSet<>();
            var deferred=new ArrayList<ActiveChunkScheduler.LoadProbe>();
            long sourceBytes=0;
            try{
                for(var probe:ordered){
                    var position=probe.position();
                    if(d.dirty.contains(position)||!d.world.hasCompleteChunk(position.x(),position.z()))continue;
                    long revision=d.world.chunkPageRevision(position.x(),position.z());
                    if(revision<=0)continue;
                    Path file=regions.resolve("r."+Math.floorDiv(position.x(),32)+"."+Math.floorDiv(position.z(),32)+".mca");
                    if(invalid.contains(file))continue;
                    RegionRead region=readers.get(file);
                    if(region==null){
                        // Fingerprint admission is optional; keep file handles and
                        // compressed bytes bounded even for a 64-region burst.
                        if(readers.size()>=8){deferred.add(probe);continue;}
                        if(!java.nio.file.Files.isRegularFile(file)){invalid.add(file);continue;}
                        try{region=new RegionRead(new AnvilRegionReader(file,Math.floorDiv(position.x(),32),
                            Math.floorDiv(position.z(),32)),new ArrayList<>());readers.put(file,region);}
                        catch(IOException|RuntimeException ex){invalid.add(file);continue;}
                    }
                    try{
                        var identity=region.reader().identity(position.x(),position.z());
                        if(identity==null)continue;
                        long allocation=(long)identity.sectors()*AnvilRegionReader.SECTOR;
                        if(sourceBytes+allocation>4L*1024*1024){deferred.add(probe);continue;}
                        var encoded=region.reader().encoded(identity);
                        sourceBytes+=encoded.byteLength();
                        byte[] hash=encoded.fingerprint();
                        if(d.fingerprints.matches(position.x(),position.z(),revision,hash))
                            region.matches().add(probe);
                    }catch(IOException|RuntimeException ex){invalid.add(file);}
                }
                var result=new ArrayList<ActiveChunkScheduler.LoadProbe>();
                for(var entry:readers.entrySet()){
                    Path file=entry.getKey();var region=entry.getValue();
                    try{
                        if(!invalid.contains(file)&&region.reader().isCurrent())result.addAll(region.matches());
                    }catch(IOException ignored){/* source changed: conservatively recapture */}
                }
                return new CachedLoadResult(result,deferred);
            }finally{
                for(var region:readers.values())try{region.reader().close();}catch(IOException ignored){}
            }
        });
    }
    public LiveArchiveGate gate(String dimension){directory(dimension);return gates.computeIfAbsent(dimension,k->new LiveArchiveGate());}
    public CompletableFuture<GeographicWorker.WriteResult> write(String dimension,int x,int z,Entry[] columns){
        return write(dimension,x,z,columns,null);
    }
    public CompletableFuture<GeographicWorker.WriteResult> write(String dimension,int x,int z,Entry[] columns,List<StructureIndex.Start> starts){
        return write(dimension,x,z,columns,starts,null);
    }
    public CompletableFuture<GeographicWorker.WriteResult> write(String dimension,int x,int z,Entry[] columns,List<StructureIndex.Start> starts,BitSet mask){
        String key=Objects.requireNonNull(dimension);directory(key);
        BitSet selected=mask==null?null:(BitSet)mask.clone();
        if(selected!=null&&(selected.isEmpty()||selected.length()>256))throw new IllegalArgumentException("Chunk patch");
        List<StructureIndex.Start> facts=starts==null?null:List.copyOf(starts);
        var snapshot=new DiskGeographicPyramid.ChunkSnapshot(x,z,columns);
        return submit(()->{
            var d=open(key);var world=d.world;var id=RegionShard.Id.ofChunk(x,z);
            long before=world.chunkPageRevision(x,z);
            if(selected==null){
                world.ensureShard(id);
                world.updateChunks(id,List.of(snapshot));
            }else world.patchChunk(x,z,snapshot.columns(),selected);
            long after=world.chunkPageRevision(x,z);
            if(before>0&&before!=after){
                int quadrant=1<<((x&1)+2*(z&1));
                d.fingerprints.advanceUnchangedPage(x&~1,z&~1,before,after,quadrant);
            }
            gate(key).committed(x,z);
            if(facts!=null)try{
                if(before==after&&after>0&&!d.structures.matches(x,z,facts))
                    d.fingerprints.invalidateBeforeMetadataChange(x,z,after);
                if(d.structures.replace(x,z,facts))structureCounter(key).incrementAndGet();
            }catch(IOException ex){throw new java.io.UncheckedIOException(ex);}
            return GeographicWorker.WriteResult.COMMITTED;
        });
    }
    public PresentationChanges presentationChanges(String dimension){
        directory(dimension);return presentations.computeIfAbsent(dimension,k->new PresentationChanges());
    }
    public CompletableFuture<MapRaster> raster(String dimension,Key key){
        directory(dimension);Objects.requireNonNull(key);
        return rasterObservation(dimension,key).thenApply(MapPresentationClient.Observation::raster);
    }
    private record RasterInput(WorldGeography.RenderPage page,long sequence){}
    /** Capture the immutable page and journal sequence in the same serialized
     * IO turn. CPU-only raster construction never holds the geographic owner.
     * A later change is visible to the presentation client's journal check. */
    public CompletableFuture<MapPresentationClient.Observation> rasterObservation(String dimension,Key key){
        directory(dimension);Objects.requireNonNull(key);
        var result=new CompletableFuture<MapPresentationClient.Observation>();
        if(closing){result.completeExceptionally(new RejectedExecutionException("World IO closing"));return result;}
        var read=submitRead(()->new RasterInput(open(dimension).world.read(key),presentationChanges(dimension).sequence()));
        result.whenComplete((value,error)->{if(result.isCancelled())read.cancel(false);});
        read.whenComplete((input,error)->{
            if(result.isDone())return;
            if(error!=null){result.completeExceptionally(error);return;}
            Runnable task=()->{
                if(result.isDone())return;
                try{result.complete(new MapPresentationClient.Observation(rasterBuilder.apply(input.page),input.sequence));}
                catch(RuntimeException ex){result.completeExceptionally(ex);}
            };
            result.whenComplete((value,ex)->{if(result.isCancelled())rasterWorker.remove(task);});
            if(result.isDone())return;
            try{rasterWorker.execute(task);if(result.isCancelled())rasterWorker.remove(task);}
            catch(RejectedExecutionException ex){result.completeExceptionally(ex);}
        });
        return result;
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
            if(d.archive==null)d.archive=new ArchiveReconciler(regions,root.resolve(directory(dimension)).resolve("source-structures-v2"),minY,height,mapper,d.structures,()->structureCounter(dimension).incrementAndGet(),System::nanoTime,d.fingerprints);
            if(dimension.equals(bootstrapDimension.get()))throw new RejectedExecutionException("Cold shard bootstrap active");
            var p=d.archive.stepAsync(d.world,d.dirty,gate(dimension),max,archiveDecode);
            var result=new ArchiveProgress(p.decoded(),p.unchanged(),p.committed(),p.deferred(),p.sourceErrors(),p.discovered(),p.pending(),p.waitingActive(),p.lastSourceError(),p.protectedConflicts(),p.lastConflict(),p.sourceChanges(),p.waitingProto(),p.protoDecoded(),p.protoReused());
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
        long deadline=System.nanoTime()+archiveBurstNanos;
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
            if(!turn.decoding()&&(p.discovered()&&(p.pending()<=p.waitingActive()+p.waitingProto()||!advanced)||sourceError&&!advanced)){
                result.complete(p);return;
            }
            // No polling thread and no busy wait. Every continuation re-enters
            // at the FIFO tail, allowing live captures and map reads between turns.
            turn.ready().whenComplete((v,ignored)->continueArchive(dimension,regions,minY,height,mapper,max,remaining-1,deadline,p,result));
        });
    }
    /** Automatically select a cold shard when game/IO pressure permits.
     * Every fourth admission is normal reconciliation, so dirty work is not starved.
     * A rejected or failed private build cannot consume the normal cursor. */
    public CompletableFuture<ArchiveProgress> archiveAutoBurst(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,int max){
        directory(dimension);Objects.requireNonNull(regions);Objects.requireNonNull(mapper);
        if(max<1||max>32)throw new IllegalArgumentException("Archive budget");
        if(max<16||archivePressure>=2||bootstrapDimension.get()!=null)return archiveBurst(dimension,regions,minY,height,mapper,max);
        return submit(()->{
            var d=open(dimension);
            if(++d.autoTurns%4==0||d.archive!=null&&(d.archive.decodePending()||d.archive.progress(d.dirty).discovered()))return List.<RegionShard.Id>of();
            var ids=new LinkedHashSet<RegionShard.Id>();
            int lanes=archivePressure==0&&max==32&&Runtime.getRuntime().availableProcessors()>=6?2:1;
            try{
                for(int i=0;i<lanes;i++){
                    var id=d.cold.next(regions,d.world);if(id==null)break;ids.add(id);
                }
            }catch(IOException ex){try{d.cold.close();}catch(IOException ignored){}}
            return List.copyOf(ids);
        }).thenCompose(ids->{
            if(ids.isEmpty()||closing||archivePressure>=2)return archiveBurst(dimension,regions,minY,height,mapper,max);
            return bootstrapShards(dimension,regions,minY,height,mapper,ids,true)
                .handle((count,error)->error==null?count:0)
                .thenCompose(count->{
                    if(count==0)return archiveBurst(dimension,regions,minY,height,mapper,archivePressure>=2?Math.min(max,8):max);
                    return submit(()->{
                        var d=open(dimension);
                        if(d.archive==null)return null;
                        var p=d.archive.progress(d.dirty);
                        return new ArchiveProgress(p.decoded(),p.unchanged(),p.committed(),p.deferred(),p.sourceErrors(),p.discovered(),p.pending(),p.waitingActive(),p.lastSourceError(),p.protectedConflicts(),p.lastConflict(),p.sourceChanges(),p.waitingProto(),p.protoDecoded(),p.protoReused());
                    }).thenCompose(progress->progress==null?archiveBurst(dimension,regions,minY,height,mapper,max):CompletableFuture.completedFuture(progress));
                });
        });
    }
    /** Explicit single-shard fast path. */
    public CompletableFuture<Integer> bootstrapShard(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,RegionShard.Id id){
        return bootstrapShards(dimension,regions,minY,height,mapper,List.of(id),false);
    }
    /** At most two disjoint private builds. One dimension admission spans all
     * workers, so the ordinary cursor cannot consume reserved candidates.
     * Owner publishes each completed shard independently, in FIFO IO order. */
    CompletableFuture<Integer> bootstrapShards(String dimension,Path regions,int minY,int height,
            OfflineRegionBackfill.Mapper mapper,List<RegionShard.Id> ids,boolean pressureAware){
        directory(dimension);Objects.requireNonNull(regions);Objects.requireNonNull(mapper);
        var requested=List.copyOf(ids);
        if(requested.isEmpty()||requested.size()>2||new HashSet<>(requested).size()!=requested.size())throw new IllegalArgumentException("Bootstrap shards");
        if(closing||!bootstrapDimension.compareAndSet(null,dimension))return CompletableFuture.completedFuture(0);
        var result=new CompletableFuture<Integer>();
        submit(()->{
            var d=open(dimension);
            if(d.archive!=null&&d.archive.decodePending())return new BootstrapAdmission(d,List.of());
            var selected=new ArrayList<RegionShard.Id>();
            for(var id:requested)if(!d.world.hasShard(id))selected.add(id);
            if(!selected.isEmpty()&&d.archive==null)d.archive=new ArchiveReconciler(regions,root.resolve(directory(dimension)).resolve("source-structures-v2"),minY,height,mapper,d.structures,()->structureCounter(dimension).incrementAndGet(),System::nanoTime,d.fingerprints);
            return new BootstrapAdmission(d,List.copyOf(selected));
        }).whenComplete((admission,admissionError)->{
            if(admissionError!=null){bootstrapDimension.compareAndSet(dimension,null);result.completeExceptionally(admissionError);return;}
            var selected=admission.ids();
            if(selected.isEmpty()||closing){bootstrapDimension.compareAndSet(dimension,null);result.complete(0);return;}
            // Capture the exact admitted resident instance; eviction invalidates promotion.
            var d=admission.dimension();
            List<CompletableFuture<Integer>> jobs=new ArrayList<>();
            for(int i=0;i<selected.size();i++){
                final int lane=i;var id=selected.get(i);
                var job=new CompletableFuture<Integer>();jobs.add(job);
                try{
                    bootstrapWorker.execute(()->{
                        LiveShardBootstrap stage;
                        try{stage=LiveShardBootstrap.build(regions,root.resolve(directory(dimension)),id,minY,height,mapper,gate(dimension),
                            ()->!closing&&(!pressureAware||archivePressure<2&&queued()<32&&(lane==0||archivePressure==0)));}
                        catch(IOException|RuntimeException|Error ex){job.completeExceptionally(ex);return;}
                        submit(()->{
                            if(closing||dimensions.get(dimension)!=d||pressureAware&&(archivePressure>=2||lane>0&&archivePressure>0))return 0;
                            return d.archive.publishBootstrap(d.world,stage);
                        }).whenComplete((count,error)->{
                            Throwable failure=error;
                            try{stage.close();}catch(IOException ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}
                            if(failure!=null)job.completeExceptionally(failure);else job.complete(count);
                        });
                    });
                }catch(RejectedExecutionException ex){job.completeExceptionally(ex);}
            }
            CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).whenComplete((v,error)->{
                int count=0;
                for(var job:jobs)if(!job.isCompletedExceptionally())count+=job.join();
                bootstrapDimension.compareAndSet(dimension,null);
                if(error!=null&&count==0)result.completeExceptionally(error);else result.complete(count);
            });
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
        archiveDecode.shutdown();bootstrapWorker.shutdown();rasterWorker.shutdown();
        long remaining=end-System.nanoTime();
        if(remaining<=0||!archiveDecode.awaitTermination(remaining,TimeUnit.NANOSECONDS))return false;
        remaining=end-System.nanoTime();
        if(remaining<=0||!bootstrapWorker.awaitTermination(remaining,TimeUnit.NANOSECONDS))return false;
        remaining=end-System.nanoTime();
        if(remaining<=0||!rasterWorker.awaitTermination(remaining,TimeUnit.NANOSECONDS))return false;
        return (t==null||!t.isAlive())&&joinBackground(end)&&!failed();
    }
}
