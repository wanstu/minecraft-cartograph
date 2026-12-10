package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.dimension.DimensionType;
import java.nio.file.Path;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.BlockPos;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.concurrent.*;

/** Development-only live capture adapter. Not deployed with V3.1. */
@Mod("cartograph_v4_dev")
public final class CartographV4Dev {
    private static final Logger LOG=LoggerFactory.getLogger("cartograph.v4.dev");
    private static volatile Runtime runtime;
    public CartographV4Dev(IEventBus modBus,net.neoforged.fml.ModContainer container){
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,V4BookConfig.SPEC);
        MapBookRegistry.register(modBus);
        modBus.addListener(CartographV4Dev::registerTeleportPayloads);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::starting);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::loaded);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::unloaded);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::ticketLevelChanged);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::saved);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::beforeTick);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::tick);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::stopped);
        NeoForge.EVENT_BUS.addListener(CartographV4Dev::profileSavedMapping);
    }
    private static void registerTeleportPayloads(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("6");
        registrar.playToServer(V5TeleportProtocol.Request.TYPE,V5TeleportProtocol.Request.CODEC,(packet,context)->
            context.enqueueWork(()->{
                if(context.player() instanceof ServerPlayer player){
                    var request=new com.wanstu.cartograph.v4.MapTeleport.Request(packet.dimension(),packet.x(),packet.y(),packet.z(),packet.mode());
                    V5TeleportAction.request(player,packet.requestId(),request,result->
                        PacketDistributor.sendToPlayer(player,new V5TeleportProtocol.Reply(packet.requestId(),result)));
                }
            }));
        registrar.playToServer(V5TeleportProtocol.Cancel.TYPE,V5TeleportProtocol.Cancel.CODEC,(packet,context)->
            context.enqueueWork(()->{
                if(context.player() instanceof ServerPlayer player)V5TeleportAction.cancel(player,packet.requestId());
            }));
        registrar.playToClient(V5TeleportProtocol.Reply.TYPE,V5TeleportProtocol.Reply.CODEC,(packet,context)->
            context.enqueueWork(()->V5TeleportClient.accept(packet)));
    }
    /** Local client access only; returned service queues all geography work off-thread. */
    private record Viewport(String dimension,int x,int z,ArchiveFocus focus){}
    private static volatile Viewport mapViewport;
    /** Priority hint only. The map never gates collection; it just pulls visible dirty chunks forward. */
    static void mapViewport(String dimension,ArchiveFocus focus){
        int chunkX=focus.x(),chunkZ=focus.z();
        var current=mapViewport;
        if(current==null||!current.dimension.equals(dimension)||current.x!=chunkX||current.z!=chunkZ||!current.focus.equals(focus))
            mapViewport=new Viewport(dimension,chunkX,chunkZ,focus);
    }
    static void clearMapViewport(){mapViewport=null;}
    static WorldIoService localPresentation(MinecraftServer server){
        Runtime current=runtime;return current!=null&&current.server==server?current.io:null;
    }
    private static void starting(ServerAboutToStartEvent e){runtime=new Runtime(e.getServer());}
    // Ceiling-covered dimensions need a separate layered cave model. Never
    // collect or present their roof as a navigable surface in the preview.
    static boolean supportsSurface(net.minecraft.world.level.Level level){
        return !level.dimensionType().hasCeiling()&&!net.minecraft.world.level.Level.NETHER.equals(level.dimension());
    }
    private static void onServer(ServerLevel level,java.util.function.Consumer<Runtime> task){
        if(!supportsSurface(level))return;
        MinecraftServer server=level.getServer();
        Runnable run=()->{
            Runtime current=runtime;
            if(current!=null&&current.server==server)task.accept(current);
        };
        if(server.isSameThread())run.run();else server.execute(run);
    }
    private static void loaded(ChunkEvent.Load e){
        if(e.getLevel() instanceof ServerLevel level&&e.getChunk() instanceof LevelChunk){
            ChunkPos p=e.getChunk().getPos();boolean newChunk=e.isNewChunk();
            onServer(level,r->{var d=r.dimension(level);d.gate.loaded(p.x,p.z);d.loaded(p.x,p.z,newChunk);});
        }
    }
    private static void unloaded(ChunkEvent.Unload e){
        if(e.getLevel() instanceof ServerLevel level){
            ChunkPos p=e.getChunk().getPos();onServer(level,r->{var d=r.dimension(level);d.scheduler.unloaded(p.x,p.z);d.pump.chunkUnloaded(p.x,p.z);d.gate.unloaded(p.x,p.z);});
        }
    }
    private static void ticketLevelChanged(net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent e){
        // isLoaded includes generation-only ticket levels (above FULL).
        // Surface capture requires a FULL LevelChunk, not a proto chunk.
        int full=net.minecraft.server.level.ChunkLevel.byStatus(net.minecraft.server.level.FullChunkStatus.FULL);
        boolean before=e.getOldTicketLevel()<=full;
        boolean after=e.getNewTicketLevel()<=full;
        if(before==after)return;
        ServerLevel level=e.getLevel();long key=e.getChunkPos();
        int x=ChunkPos.getX(key),z=ChunkPos.getZ(key);
        onServer(level,r->{
            Dimension d=r.dimensions.get(level);if(d==null)return;
            if(after)d.scheduler.resume(x,z);
            else{d.scheduler.pause(x,z);d.pump.chunkUnavailable(x,z);}
            // Keep the live/archive gate active until the actual ChunkEvent.Unload.
        });
    }
    private static void saved(ChunkDataEvent.Save e){
        if(e.getLevel() instanceof ServerLevel level&&e.getChunk() instanceof LevelChunk){
            ChunkPos p=e.getChunk().getPos();onServer(level,r->r.dimension(level).scheduler.savedObserved(p.x,p.z));
        }
    }
    public static void changed(LevelChunk chunk,BlockPos pos){
        if(runtime==null||!(chunk.getLevel() instanceof ServerLevel level)||!supportsSurface(level))return;
        if(level.getServer().isSameThread()){
            if(level.getChunkSource().getChunkNow(chunk.getPos().x,chunk.getPos().z)!=chunk)return;
            int x=pos.getX()&15,z=pos.getZ()&15;
            int floor=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR,x,z);
            int relief=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
            int min=level.getMinBuildHeight(),y=pos.getY();
            if(SurfaceChangeFilter.irrelevant(y,top,relief,floor,min,false))return;
            // Only water uses the ocean-floor height in the captured facts. For a
            // known dry top surface, changes far below both other heightmaps cannot
            // change any mapped channel. Uncertain/modded map colors stay conservative.
            if(SurfaceChangeFilter.belowSurface(y,top,relief,min)){
                try{
                    var surfacePos=new BlockPos(pos.getX(),top,pos.getZ());
                    var state=chunk.getBlockState(surfacePos);
                    var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if(id.getNamespace().equals("minecraft")&&state.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,surfacePos)
                        !=net.minecraft.world.level.material.MapColor.WATER)return;
                }catch(RuntimeException ignored){/* fall back to dirty capture */}
            }
            ChunkPos p=chunk.getPos();
            onServer(level,r->r.dimension(level).scheduler.surfaceChanged(p.x,p.z,z*16+x));
            return;
        }
        // An off-thread/modded notification cannot establish a precise column snapshot.
        ChunkPos p=chunk.getPos();onServer(level,r->r.dimension(level).scheduler.surfaceChanged(p.x,p.z));
    }
    private static void beforeTick(ServerTickEvent.Pre e){
        Runtime current=runtime;if(current!=null&&current.server==e.getServer())current.tickStarted=System.nanoTime();
    }
    private static void tick(ServerTickEvent.Post e){
        V5TeleportAction.tick(e.getServer());
        Runtime current=runtime;if(current!=null&&current.server==e.getServer())current.tick();
    }
    /** Opt-in frozen-save mapping profiler. It only reads the supplied QA copy,
     * writes to a separate output root, then shuts down this disposable server. */
    private static void profileSavedMapping(ServerStartedEvent e){
        // Never permit environment variables alone to stop a normal game/server.
        if(net.neoforged.fml.loading.FMLLoader.isProduction()||!e.getServer().isDedicatedServer()||
            !Boolean.getBoolean("cartograph.v4.profileServer"))return;
        MinecraftServer server=e.getServer();
        Thread.ofPlatform().name("cartograph-v4-saved-mapping-profile").start(()->{
            long started=System.nanoTime();
            try{
                String source=System.getenv("CARTOGRAPH_V4_PROFILE_SOURCE");
                String target=System.getenv("CARTOGRAPH_V4_PROFILE_TARGET");
                if(source==null||source.isBlank()||target==null||target.isBlank())
                    throw new IllegalArgumentException("Missing profile source or target");
                int workers=Integer.parseInt(System.getenv().getOrDefault("CARTOGRAPH_V4_PROFILE_WORKERS","2"));
                if(workers<1||workers>4)throw new IllegalArgumentException("Profile worker limit");
                Path input=Path.of(source).toRealPath();
                Path output=Path.of(target).toAbsolutePath().normalize();
                Path outputParent=output.getParent();
                if(outputParent==null)throw new java.io.IOException("Missing profile output parent");
                output=outputParent.toRealPath().resolve(output.getFileName());
                Path live=server.getWorldPath(LevelResource.ROOT).toRealPath();
                if(input.startsWith(live)||live.startsWith(input)||output.startsWith(live)||live.startsWith(output))
                    throw new java.io.IOException("Profile path overlaps running world");
                var mappingNanos=new java.util.concurrent.atomic.LongAdder();
                var mappedChunks=new java.util.concurrent.atomic.LongAdder();
                var mapper=MinecraftSurfaceFacts.savedMapper();
                var result=OfflineRegionBackfill.buildAll(input,output,-64,384,workers,snapshot->{
                    long t=System.nanoTime();
                    var columns=mapper.map(snapshot);
                    mappingNanos.add(System.nanoTime()-t);mappedChunks.increment();
                    return columns;
                });
                if(result.chunks()==0||mappedChunks.sum()!=result.chunks())throw new java.io.IOException("Incomplete mapping profile");
                LOG.info("V4 saved mapping profile complete: workers={} shards={} chunks={} pages={} flushes={} wallMs={} sourceMs={} mappingMs={} mergeMs={} encodeMs={} commitMs={}",
                    workers,result.shards(),result.chunks(),result.pages(),result.flushes(),
                    (System.nanoTime()-started)/1_000_000,result.sourceNanos()/1_000_000,mappingNanos.sum()/1_000_000,
                    result.mergeNanos()/1_000_000,result.encodeNanos()/1_000_000,result.commitNanos()/1_000_000);
            }catch(Throwable failure){
                LOG.error("V4 saved mapping profile failed",failure);
            }finally{
                server.execute(()->server.halt(false));
            }
        });
    }
    private static void stopped(ServerStoppedEvent e){
        V5TeleportAction.stopped(e.getServer());
        if(runtime==null||runtime.server!=e.getServer())return;
        try{runtime.stop();}finally{runtime=null;}
    }
    private static final class Dimension {
        final ActiveChunkScheduler scheduler;
        final ArrayDeque<ActiveChunkScheduler.LoadProbe> loadProbes=new ArrayDeque<>();
        CompletableFuture<WorldIoService.CachedLoadResult> loadProbe;
        void loaded(int x,int z,boolean newChunk){
            var probe=scheduler.loadedForProbe(x,z,newChunk);
            if(probe!=null&&loadProbes.size()<4096)loadProbes.addLast(probe);
        }
        void checkCachedLoads(WorldIoService io){
            if(loadProbe!=null&&loadProbe.isDone()){
                try{
                    var result=loadProbe.join();
                    for(var probe:result.matches())scheduler.deferCachedLoad(probe);
                    for(var probe:result.deferred())if(loadProbes.size()<4096)loadProbes.addLast(probe);
                }
                catch(CompletionException|CancellationException ignored){/* optional hint; full capture remains queued */}
                loadProbe=null;
            }
            if(loadProbe==null&&!loadProbes.isEmpty()&&!io.failed()&&io.queued()<=2){
                var batch=scheduler.takeCurrentLoadProbes(loadProbes,128,64);
                if(!batch.isEmpty())loadProbe=io.cachedLoadSources(key,regions,batch);
            }
        }

        final CapturePump pump;
        final DirtyHandoffQueue dirty=new DirtyHandoffQueue(128);
        CompletableFuture<Integer> handoff;
        final String key;
        final LiveArchiveGate gate;final Path regions;final int minY,height;
        CompletableFuture<WorldIoService.ArchiveProgress> archive;
        WorldIoService.ArchiveProgress progress;
        final ArchiveBackoff archiveBackoff=new ArchiveBackoff();
        final OfflineRegionBackfill.Mapper savedMapper=MinecraftSurfaceFacts.savedMapper();
        final ServerLevel level;
        int focusCursor;
        void prioritizePlayers(){
            var players=level.players();
            if(players.isEmpty())scheduler.focus(null);
            else{
                var p=players.get(Math.floorMod(focusCursor++,players.size())).chunkPosition();
                scheduler.focus(new ActiveChunkScheduler.Position(p.x,p.z));
            }
            var view=mapViewport;
            scheduler.viewportFocus(view!=null&&view.dimension.equals(key)?new ActiveChunkScheduler.Position(view.x,view.z):null);
        }
        Dimension(ServerLevel level,WorldIoService io){
            this.level=level;
            key=level.dimension().location().toString();
            gate=io.gate(key);
            regions=DimensionType.getStorageFolder(level.dimension(),level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region");
            minY=level.getMinBuildHeight();height=level.getHeight();
            var liveKeys=new MinecraftSurfaceFacts.LiveKeys();
            scheduler=new ActiveChunkScheduler(t->MinecraftSurfaceFacts.begin(level,t,liveKeys),12000,20,8);
            pump=new CapturePump(scheduler,(CapturePump.BatchSink)items->{
                List<WorldIoService.WriteItem> writes=new ArrayList<>(items.size());
                for(var item:items)writes.add(new WorldIoService.WriteItem(item.x(),item.z(),item.columns(),item.mask(),structureStarts(level,item.x(),item.z())));
                return io.writeBatch(key,writes);
            },64);
        }
        /** Observed start footprints from the still-loaded chunk; null if it is no longer available. */
        private static List<StructureIndex.Start> structureStarts(ServerLevel level,int x,int z){
            LevelChunk loaded=level.getChunkSource().getChunkNow(x,z);
            if(loaded==null)return null;
            var registry=level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
            var starts=new ArrayList<StructureIndex.Start>();
            for(var entry:loaded.getAllStarts().entrySet()){
                var start=entry.getValue();var id=registry.getKey(entry.getKey());
                if(start==null||!start.isValid()||id==null)continue;
                if(start.getChunkPos().x!=x||start.getChunkPos().z!=z)continue;
                var footprint=new StructureIndex.Footprint();
                var pieces=start.getPieces();
                if(pieces.size()<=4096)for(var piece:pieces){
                    var box=piece.getBoundingBox();
                    footprint.add(box.minX(),box.minZ(),box.maxX(),box.maxZ());
                }else footprint.invalidate();
                starts.add(footprint.finish(id.toString(),x,z));
            }
            return starts;
        }
        boolean coveragePending(){
            return progress==null||!progress.discovered()||progress.pending()>progress.waitingActive()+progress.waitingProto();
        }
        boolean archive(WorldIoService io,long tick,int max){
            if(archive!=null){
                if(!archive.isDone())return false;
                try{
                    var next=archive.join();
                    boolean madeProgress=progress==null||next.committed()>progress.committed()||next.unchanged()>progress.unchanged();
                    archiveBackoff.completed(tick,next.discovered(),next.pending()>next.waitingActive()+next.waitingProto(),madeProgress,progress!=null&&next.sourceErrors()>progress.sourceErrors());
                    progress=next;
                }catch(CompletionException e){archiveBackoff.failed(tick);}
                archive=null;
            }
            if(io.failed()||io.queued()>8||!archiveBackoff.due(tick,gate.hasWakeups()))return false;
            archiveBackoff.submitted(tick);
            var view=mapViewport;
            RegionShard.Id focus=null;
            if(view!=null&&view.dimension.equals(key))focus=RegionShard.Id.ofChunk(view.x,view.z);
            else if(!level.players().isEmpty()){
                var pos=level.players().get(0).chunkPosition();
                focus=RegionShard.Id.ofChunk(pos.x,pos.z);
            }
            archive=io.archiveAutoBurst(key,regions,minY,height,savedMapper,max,focus);
            return true;
        }
        void transfer(WorldIoService io){
            scheduler.drainInactiveAsync(16,dirty);
            if(handoff!=null&&handoff.isDone()){
                try{if(handoff.join()>0)archiveBackoff.wake();}
                catch(CompletionException ignored){/* scheduler retains failed receipts */}
                handoff=null;
            }
            if(dirty.size()>0&&handoff==null&&!io.failed())handoff=io.handoff(key,dirty);
        }
    }
    private static final class Runtime{
        final V4BookSurvey bookSurvey=new V4BookSurvey();
        final MinecraftServer server;
        final WorldIoService io;
        final Map<ServerLevel,Dimension> dimensions=new LinkedHashMap<>();
        int cursor,archiveCursor,maintenanceCursor;
        CompletableFuture<RegionPageStore.Compaction> maintenance;
        long tick,tickStarted;
        boolean ioFailureLogged;
        private Viewport focusTarget,focusSubmitted;
        private CompletableFuture<Boolean> focusWork;
        private boolean focusExhausted;
        private void prioritizeMapViewport(){
            var target=mapViewport;
            if(!Objects.equals(target,focusTarget)){
                focusTarget=target;focusExhausted=false;
            }
            if(focusWork!=null){
                if(!focusWork.isDone())return;
                try{if(Objects.equals(focusSubmitted,focusTarget))focusExhausted=focusWork.join();}
                catch(CompletionException ignored){/* global discovery remains authoritative */}
                focusWork=null;
            }
            if(focusTarget==null||focusExhausted||io.failed()||io.queued()>8)return;
            // Keep normal archive turns admitted independently. Only one
            // small focus batch is outstanding, never a queue of old views.
            for(Dimension d:dimensions.values())if(d.key.equals(focusTarget.dimension)){
                focusSubmitted=focusTarget;
                var submitted=focusTarget;
                focusWork=io.focusArchiveBurst(d.key,d.regions,d.minY,d.height,d.savedMapper,submitted.focus,
                    ()->Objects.equals(mapViewport,submitted));
                break;
            }
        }
        final CaptureWorkBudget work=new CaptureWorkBudget();
        final RuntimeTimingWindow timing=Boolean.getBoolean("cartograph.v4.runtimeTiming")?new RuntimeTimingWindow():null;
        Runtime(MinecraftServer server){
            this.server=server;
            io=new WorldIoService(server.getWorldPath(LevelResource.ROOT).resolve("cartograph-v4-dev"),3,128);
        }
        Dimension dimension(ServerLevel level){return dimensions.computeIfAbsent(level,l->new Dimension(l,io));}
        void tick(){
            bookSurvey.tick(server,io);
            long started=tickStarted;
            tickStarted=0;
            long captureStarted=timing!=null?System.nanoTime():0;
            try{tickWork();}
            finally{
                // Feed the full measured tick, including our post-tick collection
                // and submission overhead, into the next tick's budget.
                if(started!=0)work.sample(Math.max(0,System.nanoTime()-started),io.queued());
                io.archivePressure(coveragePending()?work.visibilityArchivePressure(io.queued()):work.level());
                if(timing!=null&&started!=0){
                    long end=System.nanoTime();
                    if(timing.add(Math.max(0,end-started),Math.max(0,end-captureStarted),io.queued(),work.level()))
                        LOG.info("V4 runtime timing (ns): {}",timing.drain());
                }
            }
        }
        private boolean coveragePending(){
            for(Dimension d:dimensions.values())if(d.coveragePending())return true;
            return false;
        }
        private void tickWork(){
            tick++;
            if(io.failed()&&!ioFailureLogged){ioFailureLogged=true;LOG.error("V4 geographic IO failed; writes suspended",io.failureCause());}
            if(tick%200==0)LOG.info("V4 collection pressure {} | live columns {} | archive batch {} | queued {} | initial coverage {}",work.level(),work.liveColumns(),coveragePending()?work.visibilityArchiveBatch(io.queued()):work.archiveBatch(),io.queued(),coveragePending());
            if(tick%200==0)for(Dimension d:dimensions.values())LOG.info("V4 capture {}: {} / {}",d.key,d.scheduler.metrics(),d.pump.metrics());
            if(tick%200==0)for(Dimension d:dimensions.values())if(d.progress!=null)LOG.info("V4 archive {}: {}",d.key,d.progress);
            if(tick%200==0){
                var t=io.bootstrapTiming();
                LOG.info("V4 cold shard timing: shards={} chunks={} readMs={} mappingMs={} mergeMs={} encodeMs={} commitMs={} publishMs={}",
                    t.shards(),t.chunks(),t.readNanos()/1_000_000,t.mappingNanos()/1_000_000,
                    t.mergeNanos()/1_000_000,t.encodeNanos()/1_000_000,t.commitNanos()/1_000_000,t.publishNanos()/1_000_000);
            }
            if(tick==1||tick%200==0)for(ServerLevel level:server.getAllLevels())if(supportsSurface(level))dimension(level);
            List<Dimension> all=new ArrayList<>(dimensions.values());
            if(all.isEmpty())return;
            if(tick%2==0)prioritizeMapViewport();
            for(Dimension d:all)d.scheduler.advance(tick);
            long start=System.nanoTime(),budget=work.liveNanos();
            // Schedule one bounded archive turn before live sampling on eligible
            // ticks. A permanently full live queue must not consume every time
            // slice before the independent saved-world path can submit work.
            boolean filling=coveragePending();
            if((filling?work.visibilityArchiveDue(tick,io.queued()):work.archiveDue(tick,io.queued()))&&!io.failed()){
                for(int i=0;i<Math.min(all.size(),4);i++){
                    Dimension d=all.get(Math.floorMod(archiveCursor++,all.size()));
                    if(d.archive(io,tick,d.coveragePending()?work.visibilityArchiveBatch(io.queued()):work.archiveBatch()))break;
                }
            }
            int columns=work.liveColumns(),visited=0;
            while(visited<all.size()&&visited<4&&columns>0&&System.nanoTime()-start<budget){
                Dimension d=all.get(Math.floorMod(cursor++,all.size()));visited++;
                d.transfer(io);
                d.checkCachedLoads(io);
                d.prioritizePlayers();
                long remaining=budget-(System.nanoTime()-start);
                if(remaining<=0)break;
                // Drain receipts even if sampling is temporarily blocked by IO pressure.
                if(io.failed()||io.queued()>=32)d.pump.tick(remaining,0,0);
                else columns-=d.pump.tick(remaining,columns,work.liveStarts());
            }
            if(maintenance!=null&&maintenance.isDone()){
                try{
                    var result=maintenance.join();
                    if(result.compacted())LOG.info("V4 compacted {} -> {} bytes ({} pages)",result.beforeBytes(),result.afterBytes(),result.pages());
                }catch(CompletionException ex){LOG.warn("V4 geographic maintenance deferred",ex.getCause());}
                maintenance=null;
            }
            if(tick%200==0&&work.maintenanceAllowed()&&maintenance==null&&!io.failed()&&io.queued()==0&&System.nanoTime()-start<budget){
                Dimension d=all.get(Math.floorMod(maintenanceCursor++,all.size()));
                maintenance=io.compactResident(d.key);
            }
        }
        void stop(){
            for(Dimension d:dimensions.values()){if(d.loadProbe!=null)d.loadProbe.cancel(false);d.loadProbes.clear();d.pump.abandonPartial();d.scheduler.prepareShutdown();}
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
            try{
                for(Dimension d:dimensions.values()){
                    while(d.scheduler.metrics().inactivePending()>0&&System.nanoTime()<deadline&&!io.failed()){
                        d.transfer(io);
                        // A turn can consume only completed receipts without
                        // submitting a new batch. Continue until every pending
                        // revision is examined, not just until the future is null.
                        if(d.handoff!=null)d.handoff.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);
                    }
                    if(d.scheduler.metrics().inactivePending()>0)LOG.warn("V4 pending shutdown handoff for {}: {}",d.key,d.scheduler.metrics().inactivePending());
                    d.dirty.closeInput();
                }
            }catch(Exception e){LOG.error("V4 shutdown dirty handoff failed",e);}
            try{if(!io.close(15,TimeUnit.SECONDS)){
                if(io.failed())LOG.error("V4 geographic IO shutdown failed",io.failureCause());
                else LOG.warn("V4 IO drain timed out");
            }}
            catch(InterruptedException e){Thread.currentThread().interrupt();}
            dimensions.clear();
        }
    }
}
