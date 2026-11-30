package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static com.wanstu.cartograph.v4.RegionPageStore.Entry;

public final class LiveFingerprintSiblingTest {
    private static final String KEY="minecraft:overworld";
    private static final OfflineRegionBackfill.Mapper MAPPER=s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s));
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static WorldIoService.ArchiveProgress drain(WorldIoService io,Path source)throws Exception{
        for(int i=0;i<30;i++){
            var p=io.archiveBurst(KEY,source,-16,16,MAPPER,8).get(10,TimeUnit.SECONDS);
            check(p.sourceErrors()==0&&p.protectedConflicts()==0,"source failure "+p);
            if(p.discovered()&&p.pending()==0)return p;
        }
        throw new AssertionError("Archive not exhausted");
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-live-fingerprint-");
        try{
            Path source=Files.createDirectory(root.resolve("region")),target=root.resolve("geo");
            ArchiveBurstTest.fixture(source.resolve("r.0.0.mca"),2);
            Entry[] original=ArchiveReconcilerTest.map(SavedChunkSurface.decode(SavedChunkSurfaceTest.fixture("minecraft:full",0,0),0,0,-16,16));
            var originalStarts=SavedChunkSurface.decode(SavedChunkSurfaceTest.fixture("minecraft:full",0,0),0,0,-16,16).starts();
            var io=new WorldIoService(target,1,16);
            try{var p=drain(io,source);check(p.decoded()==2&&p.committed()==2,"initial two chunks");}
            finally{check(io.close(15,TimeUnit.SECONDS),"initial close");}
            // Live write before the archive object even exists on restart.
            io=new WorldIoService(target,1,16);
            try{
                Entry[] changed=original.clone();
                changed[0]=Entry.leaf(new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK),100,100,0,1,2,3);
                io.write(KEY,0,0,changed,originalStarts).get(10,TimeUnit.SECONDS);
            }finally{check(io.close(15,TimeUnit.SECONDS),"live close");}
            io=new WorldIoService(target,1,16);
            try{
                var p=drain(io,source);
                check(p.decoded()==1&&p.unchanged()==1&&p.committed()==1,"only changed quadrant redecoded "+p);
            }finally{check(io.close(15,TimeUnit.SECONDS),"restart close");}
            // Metadata-only update must invalidate its own fingerprint even with no terrain change.
            io=new WorldIoService(target,1,16);
            try{
                io.write(KEY,0,0,original,List.of(new StructureIndex.Start("test:new_structure",0,0))).get(10,TimeUnit.SECONDS);
            }finally{check(io.close(15,TimeUnit.SECONDS),"metadata close");}
            io=new WorldIoService(target,1,16);
            try{
                var p=drain(io,source);
                check(p.decoded()==1&&p.unchanged()==2&&p.committed()==0,"metadata revalidated, sibling reused "+p);
            }finally{check(io.close(15,TimeUnit.SECONDS),"metadata restart close");}
            io=new WorldIoService(target,1,16);
            try{
                var p=drain(io,source);
                check(p.decoded()==0&&p.unchanged()==2&&p.committed()==0,"clean restart zero decodes "+p);
            }finally{check(io.close(15,TimeUnit.SECONDS),"final close");}
            System.out.println("PASS: live terrain change retains exact sibling fingerprint; metadata-only change invalidated; clean restart zero decodes");
        }finally{ScaleTest.delete(root);}
    }
}
