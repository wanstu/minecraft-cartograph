package com.wanstu.cartograph.v4;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.*;
public final class WorldIoServiceTest {
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-world-io-");
        try{
            var leaf=Entry.leaf(new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK),70,70,0,1,2,3);
            Entry[] columns=new Entry[256];Arrays.fill(columns,leaf);
            Path dimension=root.resolve(HexFormat.of().formatHex("minecraft:overworld".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            Path abandoned=Files.createDirectories(dimension.resolve(".archive-stage-123/.building-456"));
            Files.writeString(abandoned.resolve("pages.cv4log"),"unpublished incomplete data");
            Path building=Files.createDirectories(dimension.resolve(".building-789"));
            Files.writeString(building.resolve("pages.cv4log"),"private incomplete data");
            Path unrelated=Files.createDirectories(dimension.resolve(".archive-stage-not-managed"));
            Files.writeString(unrelated.resolve("keep"),"unrelated");
            Path outside=Files.createDirectory(root.resolve("outside"));
            Files.writeString(outside.resolve("keep"),"external");
            // On platforms permitting symlinks, deleting a private stage must
            // remove only its link, not the external target.
            try{Files.createSymbolicLink(abandoned.resolve("outside"),outside);}
            catch(UnsupportedOperationException|java.io.IOException|SecurityException ignored){}
            var io=new WorldIoService(root,1,16);
            try{
                check(io.write("minecraft:overworld",-1,0,columns).get(15,TimeUnit.SECONDS)==GeographicWorker.WriteResult.COMMITTED,"live commit");
                check(Files.notExists(dimension.resolve(".archive-stage-123"))&&Files.notExists(building),"abandoned private stages removed on first open");
                check(Files.exists(unrelated.resolve("keep"))&&Files.exists(outside.resolve("keep")),"unrelated data preserved");
                Path active=Files.createDirectory(dimension.resolve(".archive-stage-456"));
                Files.writeString(active.resolve("keep"),"current session stage");
                var key=Key.of(new GeographicPyramid.Cell(0,-16,0));
                var original=io.read("minecraft:overworld",key).get(15,TimeUnit.SECONDS);check(original.data().size()==256,"world read");
                check(io.read("minecraft:the_nether",key).get(15,TimeUnit.SECONDS).data().size()==0,"dimension separation");
                var reopened=io.read("minecraft:overworld",key).get(15,TimeUnit.SECONDS);check(reopened.data().size()==256&&reopened.generation()!=original.generation(),"dimension eviction and reopen has distinct upload token");
                check(Files.exists(active.resolve("keep")),"dimension eviction must not sweep a current-session stage");
                var feed=io.presentationChanges("minecraft:overworld");
                long before=feed.sequence();
                var raster=io.raster("minecraft:overworld",key).get(15,TimeUnit.SECONDS);
                check(raster.coverage(16)==255,"async raster from real geography");
                io.write("minecraft:overworld",-1,0,columns).get(15,TimeUnit.SECONDS);
                check(feed.sequence()==before,"no-op snapshot does not invalidate");
                Entry[] changed=columns.clone();changed[0]=Entry.leaf(leaf.feature(),75,75,0,1,2,3);
                io.write("minecraft:overworld",-1,0,changed).get(15,TimeUnit.SECONDS);
                check(feed.since(before).keys().contains(key)&&feed.since(before).keys().size()==11,"durable local invalidation");
                var updated=io.raster("minecraft:overworld",key).get(15,TimeUnit.SECONDS);
                check(updated.generation()!=raster.generation()&&updated.surface(16)==75,"updated async raster");
                var start=new StructureIndex.Start("minecraft:village_plains",-1,0);
                var area=new StructureIndex.Bounds(-2,-2,2,2);
                long rev=io.structureRevision("minecraft:overworld"),geo=feed.sequence();
                io.write("minecraft:overworld",-1,0,changed,List.of(start)).get(15,TimeUnit.SECONDS);
                check(io.structureRevision("minecraft:overworld")==rev+1&&feed.sequence()==geo,"structure only change");
                check(io.structures("minecraft:overworld",area).get(15,TimeUnit.SECONDS).starts().equals(List.of(start)),"observed live structure");
                io.write("minecraft:overworld",-1,0,changed,List.of(start)).get(15,TimeUnit.SECONDS);
                check(io.structureRevision("minecraft:overworld")==rev+1,"structure no-op");
                check(io.structures("minecraft:the_nether",area).get(15,TimeUnit.SECONDS).starts().isEmpty(),"structure dimension isolation");
                var region=NamedRegionTest.region(1,-10,-20,10,20);
                var regionChange=NamedRegionTest.change(MarkerStore.Action.UPSERT,region);
                long geoBeforeRegion=feed.sequence();
                var regions=io.changeRegion("minecraft:overworld",0,regionChange).get(15,TimeUnit.SECONDS);
                check(regions.active().equals(List.of(region))&&regions.revision()==1,"async region commit");
                check(io.namedRegions("minecraft:the_nether").get(15,TimeUnit.SECONDS).active().isEmpty(),"region dimension isolation");
                check(feed.sequence()==geoBeforeRegion,"region does not invalidate terrain");
                var marker=MarkerStoreTest.marker(1);
                var markerChange=MarkerStoreTest.change(MarkerStore.Action.UPSERT,marker);
                var markers=io.changeMarker("minecraft:overworld",0,markerChange).get(15,TimeUnit.SECONDS);
                check(markers.active().equals(List.of(marker))&&markers.revision()==1,"async marker commit");
                check(io.markers("minecraft:the_nether").get(15,TimeUnit.SECONDS).active().isEmpty(),"marker dimension isolation");
                try{
                    io.changeMarker("minecraft:overworld",0,markerChange).get(15,TimeUnit.SECONDS);
                    throw new AssertionError("Stale marker accepted");
                }catch(ExecutionException expected){check(expected.getCause() instanceof IllegalStateException,"stale marker failure");}
                check(io.markers("minecraft:overworld").get(15,TimeUnit.SECONDS).equals(markers),"stale mutation preserves data");
                var queue=new DirtyHandoffQueue(4);
                var receipt=queue.submit(new InactiveDirty(new Position(-1,0),1));
                check(io.handoff("minecraft:overworld",queue).get(15,TimeUnit.SECONDS)==1&&receipt.isDone(),"dirty handoff");
            }finally{check(io.close(15,TimeUnit.SECONDS),"drained close");}
            io=new WorldIoService(root,1,16);
            try{
                check(io.pendingDirty("minecraft:overworld").get(15,TimeUnit.SECONDS)==1,"durable dirty restart");
                check(Files.notExists(dimension.resolve(".archive-stage-456")),"new session sweeps stale private stage");
                check(Files.exists(unrelated.resolve("keep"))&&Files.exists(outside.resolve("keep")),"restart preserves unrelated data");
                check(io.namedRegions("minecraft:overworld").get(15,TimeUnit.SECONDS).active().equals(List.of(NamedRegionTest.region(1,-10,-20,10,20))),"region restart");
                check(io.structures("minecraft:overworld",new StructureIndex.Bounds(-2,-2,2,2)).get(15,TimeUnit.SECONDS).starts().equals(List.of(new StructureIndex.Start("minecraft:village_plains",-1,0))),"structure restart");
                check(io.pendingDirty("minecraft:the_nether").get(15,TimeUnit.SECONDS)==0,"dirty dimension separation");
                check(io.markers("minecraft:overworld").get(15,TimeUnit.SECONDS).active().equals(List.of(MarkerStoreTest.marker(1))),"markers restart");
                Path markerFile=root.resolve(HexFormat.of().formatHex("minecraft:overworld".getBytes(java.nio.charset.StandardCharsets.UTF_8))).resolve("markers.cv4");
                byte[] broken=Files.readAllBytes(markerFile);broken[broken.length-1]^=1;Files.write(markerFile,broken);
                try{
                    io.markers("minecraft:overworld").get(15,TimeUnit.SECONDS);
                    throw new AssertionError("Corrupt marker read accepted");
                }catch(ExecutionException expected){check(expected.getCause() instanceof java.io.UncheckedIOException,"marker corruption failure");}
                check(!io.failed()&&io.raster("minecraft:overworld",Key.of(new GeographicPyramid.Cell(0,-16,0))).get(15,TimeUnit.SECONDS).surface(16)==75,"marker failure does not poison geography");
            }finally{check(io.close(15,TimeUnit.SECONDS),"close");}
            // Block the single owner so cancellation is deterministic: queued
            // presentation reads must disappear, but durable writes must survive.
            var cancelIo=new WorldIoService(root.resolve("cancel-reads"),1,8);
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            var calls=new java.util.concurrent.atomic.AtomicInteger();
            try{
                var running=cancelIo.submitRead(()->{
                    entered.countDown();
                    if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("test release timeout");
                    calls.incrementAndGet();return 1;
                });
                check(entered.await(5,TimeUnit.SECONDS),"owner entered");
                var queuedRead=cancelIo.submitRead(()->{calls.incrementAndGet();return 2;});
                var actualRaster=cancelIo.rasterObservation("minecraft:overworld",new Key(0,0,0));
                var durable=cancelIo.write("minecraft:overworld",0,0,columns);
                check(cancelIo.queued()==3,"three queued operations");
                check(queuedRead.cancel(false)&&actualRaster.cancel(false),"cancel queued reads");
                check(cancelIo.queued()==1,"queue capacity released immediately");
                check(running.cancel(false),"cancel running receipt without interrupt");
                check(durable.cancel(false),"cancel durable receipt only");
                check(cancelIo.queued()==1,"durable operation remains queued");
                release.countDown();
                var verified=cancelIo.raster("minecraft:overworld",new Key(0,0,0)).get(15,TimeUnit.SECONDS);
                check(calls.get()==1&&verified.coverage(0)==255&&!cancelIo.failed(),"running read finishes; queued reads skipped; write survives");
            }finally{release.countDown();check(cancelIo.close(15,TimeUnit.SECONDS),"cancel test close");}
            // Deterministically reproduce the idle-worker interrupt left by
            // graceful executor shutdown, with the real fingerprint force path.
            Path flushRoot=root.resolve("shutdown-fingerprints");
            var fingerprints=new SourceFingerprints(flushRoot);
            byte[] hash=new byte[32];hash[0]=42;
            fingerprints.record(-1,0,7,hash);
            Thread.currentThread().interrupt();
            try{
                WorldIoService.finishGracefulIo(()->{
                    check(!Thread.currentThread().isInterrupted(),"idle interrupt cleared before durable force");
                    try{fingerprints.flush();}catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
                });
                check(Thread.currentThread().isInterrupted(),"original interrupt restored after cleanup");
            }finally{Thread.interrupted();}
            check(new SourceFingerprints(flushRoot).matches(-1,0,7,hash),"shutdown fingerprint durable");
            Path invalid=root.resolve("not-a-directory");
            Files.write(invalid,new byte[]{1});
            var brokenIo=new WorldIoService(invalid,1,16);
            Throwable first;
            try{
                try{brokenIo.pendingDirty("minecraft:overworld").get(15,TimeUnit.SECONDS);throw new AssertionError("invalid root accepted");}
                catch(ExecutionException expected){check(expected.getCause() instanceof java.io.IOException,"first IO error");}
                first=brokenIo.failureCause();
                check(first!=null&&brokenIo.failed(),"fatal cause exposed");
                try{brokenIo.pendingDirty("minecraft:the_nether").get(15,TimeUnit.SECONDS);throw new AssertionError("failed owner accepted work");}
                catch(ExecutionException expected){check(expected.getCause().getCause()==first,"later operation preserves first cause");}
            }finally{check(!brokenIo.close(15,TimeUnit.SECONDS),"fatal close reports failure");}
            check(brokenIo.failureCause()==first,"first failure retained after shutdown");
            System.out.println("PASS: shared world IO, dimension isolation/eviction, live snapshot durable, read, dirty handoff and restart, marker durable receipts and corruption isolation");
        }finally{ScaleTest.delete(root);}
    }
}
