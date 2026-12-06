package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapTeleport;
import com.wanstu.cartograph.v4.MapTeleport.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Integrated-server action. Does not load or generate chunks, even for an operator. */
final class V5TeleportAction {
    private V5TeleportAction(){}
    static boolean allowed(ServerPlayer player){
        return player!=null&&player.isAlive()&&!player.isSpectator()&&
            (player.server.isSingleplayerOwner(player.getGameProfile())||player.hasPermissions(2));
    }
    static CompletableFuture<Result> request(MinecraftServer server,UUID player,Request request){
        var future=new CompletableFuture<Result>();
        if(server==null){future.complete(Result.UNAVAILABLE);return future;}
        server.execute(()->{
            try{
                var p=server.getPlayerList().getPlayer(player);
                if(p==null||CartographV4Dev.localPresentation(server)==null){future.complete(Result.UNAVAILABLE);return;}
                ServerLevel level=p.serverLevel();
                var result=MapTeleport.validate(request,level.dimension().location().toString(),allowed(p),level.getMinBuildHeight(),level.getMaxBuildHeight());
                if(result!=Result.SUCCESS){future.complete(result);return;}
                int x=request.x(),z=request.z();
                if(!level.getWorldBorder().isWithinBounds(new BlockPos(x,level.getMinBuildHeight(),z))){future.complete(Result.OUT_OF_BOUNDS);return;}
                // No chunk tickets or getChunk calls. Check the complete collision
                // footprint plus a one-block margin before inspecting any block.
                for(int cx=Math.floorDiv(x-1,16);cx<=Math.floorDiv(x+1,16);cx++)
                    for(int cz=Math.floorDiv(z-1,16);cz<=Math.floorDiv(z+1,16);cz++)
                        if(level.getChunkSource().getChunkNow(cx,cz)==null){future.complete(Result.NOT_LOADED);return;}
                var chunk=level.getChunkSource().getChunkNow(Math.floorDiv(x,16),Math.floorDiv(z,16));
                int surface=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
                Integer y=MapTeleport.landing(request,surface,level.getMinBuildHeight(),level.getMaxBuildHeight(),v->safe(level,p,x,v,z));
                if(y==null){future.complete(Result.UNSAFE);return;}
                p.teleportTo(level,x+.5,y,z+.5,p.getYRot(),p.getXRot());p.fallDistance=0;
                future.complete(Result.SUCCESS);
            }catch(RuntimeException e){
                org.slf4j.LoggerFactory.getLogger("cartograph.v5.teleport").warn("Teleport failed",e);future.complete(Result.FAILED);
            }
        });
        return future;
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
