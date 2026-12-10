package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapTeleport;
import com.wanstu.cartograph.v4.MapTeleport.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Server-authoritative teleport. Saved FULL chunks may be loaded; absent chunks are never generated. */
final class V5TeleportAction {
    private static final Map<UUID,Pending> PENDING=new ConcurrentHashMap<>();
    private record Pending(ServerPlayer sender,int requestId,long started,Consumer<Result> reply){}
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("cartograph.v5.teleport");
    private V5TeleportAction(){}
    private record Need(Chunk chunk,LevelChunk initiallyLoaded,CompletableFuture<Optional<CompoundTag>> disk){}
    static boolean allowed(ServerPlayer player){
        return player!=null&&player.isAlive()&&!player.isSpectator()&&
            (player.server.isSingleplayerOwner(player.getGameProfile())||player.hasPermissions(2));
    }
    static void request(ServerPlayer sender,int requestId,Request request,Consumer<Result> reply){
        MinecraftServer server=sender.server;
        long started=System.nanoTime();
        server.execute(()->{
            UUID id=sender.getUUID();
            ServerPlayer player=server.getPlayerList().getPlayer(id);
            if(player!=sender){return;}
            var pending=new Pending(sender,requestId,started,reply);
            if(PENDING.putIfAbsent(id,pending)!=null){reply.accept(Result.FAILED);return;}
            if(!active(pending))return;
            try{
                Result invalid=validate(player,request);
                if(invalid!=Result.SUCCESS){finish(pending,invalid);return;}
                ServerLevel level=player.serverLevel();
                var needs=new ArrayList<Need>(4);
                for(Chunk c:MapTeleport.footprint(request.x(),request.z())){
                    LevelChunk loaded=level.getChunkSource().getChunkNow(c.x(),c.z());
                    var disk=loaded==null?level.getChunkSource().chunkMap.read(new ChunkPos(c.x(),c.z())):null;
                    needs.add(new Need(c,loaded,disk));
                }
                CompletableFuture<?>[] reads=needs.stream().filter(n->n.disk()!=null).map(Need::disk).toArray(CompletableFuture[]::new);
                CompletableFuture.allOf(reads).whenComplete((ignored,error)->{
                    try{server.execute(()->complete(pending,request,needs,error));}
                    catch(RuntimeException stopped){PENDING.remove(id,pending);}
                });
            }catch(RuntimeException error){
                org.slf4j.LoggerFactory.getLogger("cartograph.v5.teleport").warn("Teleport request setup failed",error);
                finish(pending,Result.FAILED);
            }
        });
    }
    private static Result validate(ServerPlayer player,Request request){
        ServerLevel level=player.serverLevel();
        var result=MapTeleport.validate(request,level.dimension().location().toString(),allowed(player),level.getMinBuildHeight(),level.getMaxBuildHeight());
        if(result!=Result.SUCCESS)return result;
        return level.getWorldBorder().isWithinBounds(new BlockPos(request.x(),level.getMinBuildHeight(),request.z()))?Result.SUCCESS:Result.OUT_OF_BOUNDS;
    }
    private static void complete(Pending pending,Request request,List<Need> needs,Throwable error){
        if(!active(pending))return;
        try{
            ServerPlayer player=pending.sender();
            Result invalid=validate(player,request);
            if(invalid!=Result.SUCCESS){finish(pending,invalid);return;}
            if(error!=null){finish(pending,Result.FAILED);return;}
            ServerLevel level=player.serverLevel();
            // Verify every unloaded chunk is already persisted at FULL status before
            // asking vanilla's chunk manager to load it. No missing/partial chunk is generated.
            for(Need n:needs){
                if(level.getChunkSource().getChunkNow(n.chunk().x(),n.chunk().z())!=null)continue;
                if(n.initiallyLoaded()!=null){finish(pending,Result.NOT_LOADED);return;}
                CompoundTag saved=n.disk().join().orElse(null);
                ChunkStatus status=saved==null?null:ChunkStatus.byName(saved.getString("Status"));
                if(status==null||!status.isOrAfter(ChunkStatus.FULL)){finish(pending,Result.NOT_GENERATED);return;}
            }
            var loaded=new HashMap<Chunk,LevelChunk>();
            for(Need n:needs){
                if(!active(pending))return;
                LevelChunk chunk=level.getChunkSource().getChunkNow(n.chunk().x(),n.chunk().z());
                if(chunk==null){
                    var access=level.getChunkSource().getChunk(n.chunk().x(),n.chunk().z(),ChunkStatus.FULL,true);
                    if(!(access instanceof LevelChunk full)){finish(pending,Result.NOT_GENERATED);return;}
                    chunk=full;
                }
                loaded.put(n.chunk(),chunk);
            }
            if(!active(pending))return;
            var target=loaded.get(new Chunk(Math.floorDiv(request.x(),16),Math.floorDiv(request.z(),16)));
            if(target==null){finish(pending,Result.NOT_LOADED);return;}
            int localX=request.x()&15,localZ=request.z()&15;
            int surface=Math.max(target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,localX,localZ),
                target.getHeight(Heightmap.Types.WORLD_SURFACE,localX,localZ))+4;
            Integer y=MapTeleport.landing(request,surface,level.getMinBuildHeight(),level.getMaxBuildHeight(),v->safe(level,player,request.x(),v,request.z()));
            if(y==null){finish(pending,Result.UNSAFE);return;}
            if(!active(pending))return;
            Result current=validate(player,request);
            if(current!=Result.SUCCESS){finish(pending,current);return;}
            player.teleportTo(level,request.x()+.5,y,request.z()+.5,player.getYRot(),player.getXRot());
            player.fallDistance=0;
            finish(pending,Result.SUCCESS);
        }catch(RuntimeException e){
            org.slf4j.LoggerFactory.getLogger("cartograph.v5.teleport").warn("Teleport failed",e);
            finish(pending,Result.FAILED);
        }
    }
    /** Called only on the server thread; identity guards late IO completions and reconnects. */
    private static boolean active(Pending p){
        if(PENDING.get(p.sender().getUUID())!=p)return false;
        if(p.sender().server.getPlayerList().getPlayer(p.sender().getUUID())!=p.sender()){
            PENDING.remove(p.sender().getUUID(),p);return false;
        }
        if(MapTeleport.expired(p.started(),System.nanoTime(),MapTeleport.SERVER_TIMEOUT_NANOS)){
            finish(p,Result.TIMEOUT);return false;
        }
        return true;
    }
    static void cancel(ServerPlayer sender,int requestId){
        var p=PENDING.get(sender.getUUID());
        if(p!=null&&p.sender()==sender&&p.requestId()==requestId)finish(p,Result.CANCELLED);
    }
    static void tick(MinecraftServer server){
        for(var p:PENDING.values())if(p.sender().server==server)active(p);
    }
    static void stopped(MinecraftServer server){
        PENDING.entrySet().removeIf(e->e.getValue().sender().server==server);
    }
    private static void finish(Pending p,Result result){
        if(!PENDING.remove(p.sender().getUUID(),p))return;
        if(p.sender().server.getPlayerList().getPlayer(p.sender().getUUID())!=p.sender())return;
        try{p.reply().accept(result);}catch(RuntimeException disconnected){LOG.debug("Teleport reply unavailable",disconnected);}
    }
    private static boolean hazardous(net.minecraft.world.level.block.state.BlockState state){
        return state.is(Blocks.FIRE)||state.is(Blocks.SOUL_FIRE)||state.is(Blocks.MAGMA_BLOCK)||state.is(Blocks.CACTUS)||
            state.is(Blocks.CAMPFIRE)||state.is(Blocks.SOUL_CAMPFIRE)||state.is(Blocks.POWDER_SNOW)||state.is(Blocks.SWEET_BERRY_BUSH)||state.is(Blocks.WITHER_ROSE);
    }
    private static boolean safe(ServerLevel level,ServerPlayer player,int x,int y,int z){
        var feet=new BlockPos(x,y,z);var below=feet.below();var head=feet.above();
        var support=level.getBlockState(below);var f=level.getBlockState(feet);var h=level.getBlockState(head);
        if(hazardous(support)||hazardous(f)||hazardous(h)||!support.getFluidState().isEmpty()||!f.getFluidState().isEmpty()||!h.getFluidState().isEmpty()||
            !support.isFaceSturdy(level,below,net.minecraft.core.Direction.UP)||!f.getCollisionShape(level,feet).isEmpty()||!h.getCollisionShape(level,head).isEmpty())return false;
        AABB box=player.getBoundingBox().move(x+.5-player.getX(),y-player.getY(),z+.5-player.getZ());
        return level.getWorldBorder().isWithinBounds(box)&&level.noCollision(player,box);
    }
}
