package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import java.io.IOException;
import java.nio.file.Path;

/** Explicit offline/copy-only entrypoint. Call after registries are initialized, off the tick thread. */
public final class FrozenSaveCapture {
    private FrozenSaveCapture(){}
    public static OfflineRegionBackfill.BulkResult buildAll(Path regions,Path newGeography,int minY,int height,int workers)
            throws IOException,InterruptedException{
        // One cache per bounded executor worker; no sharing of mutable mapping state.
        return OfflineRegionBackfill.buildAll(regions,newGeography,minY,height,workers,MinecraftSurfaceFacts.savedMapper());
    }
    public static FreshRegionBuilder.Result buildShard(Path regions,Path newGeography,RegionShard.Id shard,
                                                       int minY,int height)throws IOException{
        return OfflineRegionBackfill.buildShard(regions,newGeography,shard,minY,height,MinecraftSurfaceFacts.savedMapper());
    }
}