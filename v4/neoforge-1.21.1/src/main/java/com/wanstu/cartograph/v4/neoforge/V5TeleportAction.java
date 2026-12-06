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
    private static final Set<UUID> PENDING=ConcurrentHashMap.newKeySet();
    private V5TeleportAction(){}
    private record Need(Chunk chunk,LevelChunk initiallyLoaded,CompletableFuture<Optional<CompoundTag>> disk){}
    static boolean allowed(ServerPlayer player){
        return player!=null&&player.isAlive()&&!player.isSpectator()&&
            (player.server.isSingleplayerOwner(player.getGameProfile())||player.hasPermissions(2));
    }
    static void request(ServerPlayer sender,Request request,Consumer<Result> reply){
        MinecraftServer server=sender.server;
        server.execute(()->{
            UUID id=sender.getUUID();
            ServerPlayer player=server.getPlayerList().getPlayer(id);
            if(player==null){reply.accept(Result.UNAVAILABLE);return;}
            if(!PENDING.add(id)){reply.accept(Result.FAILED);return;}
            try{
                Result invalid=validate(player,request);
                if(invalid!=Result.SUCCESS){finish(id,reply,invalid);return;}
                ServerLevel level=player.serverLevel();
                var needs=new ArrayList<Need>(4);
                for(Chunk c:MapTeleport.footprint(request.x(),request.z())){
                    LevelChunk loaded=level.getChunkSource().getChunkNow(c.x(),c.z());
                    var disk=loaded==null?level.getChunkSource().chunkMap.read(new ChunkPos(c.x(),c.z())):null;
                    needs.add(new Need(c,loaded,disk));
                }
                CompletableFuture<?>[] reads=needs.stream().filter(n->n.disk()!=null).map(Need::disk).toArray(CompletableFuture[]::new);
                CompletableFuture.allOf(reads).whenComplete((ignored,error)->{
                    try{server.execute(()->complete(server,id,request,needs,error,reply));}
                    catch(RuntimeException stopped){PENDING.remove(id);}
                });
            }catch(RuntimeException error){
                org.slf4j.LoggerFactory.getLogger("cartograph.v5.teleport").warn("Teleport request setup failed",error);
                finish(id,reply,Result.FAILED);
            }
        });
    }
    private static Result validate(ServerPlayer player,Request request){
        ServerLevel level=player.serverLevel();
        var result=MapTeleport.validate(request,level.dimension().location().toString(),allowed(player),level.getMinBuildHeight(),level.getMaxBuildHeight());
        if(result!=Result.SUCCESS)return result;
        return level.getWorldBorder().isWithinBounds(new BlockPos(request.x(),level.getMinBuildHeight(),request.z()))?Result.SUCCESS:Result.OUT_OF_BOUNDS;
    }
    private static void complete(MinecraftServer server,UUID id,Request request,List<Need> needs,Throwable error,Consumer<Result> reply){
        try{
            ServerPlayer player=server.getPlayerList().getPlayer(id);
            if(player==null){finish(id,reply,Result.UNAVAILABLE);return;}
            Result invalid=validate(player,request);
            if(invalid!=Result.SUCCESS){finish(id,reply,invalid);return;}
            if(error!=null){finish(id,reply,Result.FAILED);return;}
            ServerLevel level=player.serverLevel();
            // Verify every unloaded chunk is already persisted at FULL status before
            // asking vanilla's chunk manager to load it. No missing/partial chunk is generated.
            for(Need n:needs){
                if(level.getChunkSource().getChunkNow(n.chunk().x(),n.chunk().z())!=null)continue;
                if(n.initiallyLoaded()!=null){finish(id,reply,Result.NOT_LOADED);return;}
                CompoundTag saved=n.disk().join().orElse(null);
                ChunkStatus status=saved==null?null:ChunkStatus.byName(saved.getString("Status"));
                if(status==null||!status.isOrAfter(ChunkStatus.FULL)){finish(id,reply,Result.NOT_GENERATED);return;}
            }
            var loaded=new HashMap<Chunk,LevelChunk>();
            for(Need n:needs){
                LevelChunk chunk=level.getChunkSource().getChunkNow(n.chunk().x(),n.chunk().z());
                if(chunk==null){
                    var access=level.getChunkSource().getChunk(n.chunk().x(),n.chunk().z(),ChunkStatus.FULL,true);
                    if(!(access instanceof LevelChunk full)){finish(id,reply,Result.NOT_GENERATED);return;}
                    chunk=full;
                }
                loaded.put(n.chunk(),chunk);
            }
            var target=loaded.get(new Chunk(Math.floorDiv(request.x(),16),Math.floorDiv(request.z(),16)));
            if(target==null){finish(id,reply,Result.NOT_LOADED);return;}
            int localX=request.x()&15,localZ=request.z()&15;
            int surface=Math.max(target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,localX,localZ),
                target.getHeight(Heightmap.Types.WORLD_SURFACE,localX,localZ))+4;
            Integer y=MapTeleport.landing(request,surface,level.getMinBuildHeight(),level.getMaxBuildHeight(),v->safe(level,player,request.x(),v,request.z()));
            if(y==null){finish(id,reply,Result.UNSAFE);return;}
            player.teleportTo(level,request.x()+.5,y,request.z()+.5,player.getYRot(),player.getXRot());
            player.fallDistance=0;
            finish(id,reply,Result.SUCCESS);
        }catch(RuntimeException e){
            org.slf4j.LoggerFactory.getLogger("cartograph.v5.teleport").warn("Teleport failed",e);
            finish(id,reply,Result.FAILED);
        }
    }
    private static void finish(UUID id,Consumer<Result> reply,Result result){
        try{reply.accept(result);}finally{PENDING.remove(id);}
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
