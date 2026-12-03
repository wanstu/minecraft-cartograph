package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import java.util.concurrent.*;

final class V4RegionState {
    private final WorldIoService io;
    private final String dimension;
    private CompletableFuture<NamedRegionStore.Snapshot> pending;
    NamedRegionStore.Snapshot snapshot;
    long completed;
    boolean success;
    String error;
    V4RegionState(WorldIoService io,String dimension){this.io=io;this.dimension=dimension;reload();}
    boolean busy(){return pending!=null;}
    void reload(){if(!busy()){error=null;pending=io.namedRegions(dimension);}}
    boolean change(NamedRegionStore.Change change){
        if(busy()||snapshot==null)return false;
        error=null;pending=io.changeRegion(dimension,snapshot.revision(),change);return true;
    }
    void tick(){
        if(pending==null||!pending.isDone())return;
        try{snapshot=pending.join();success=true;error=null;}
        catch(CompletionException|CancellationException e){success=false;org.slf4j.LoggerFactory.getLogger("cartograph.v4.regions").warn("Region operation failed",e);error=net.minecraft.network.chat.Component.translatable("cartograph_v4.manager.region_error").getString();}
        finally{pending=null;completed++;}
    }
}
