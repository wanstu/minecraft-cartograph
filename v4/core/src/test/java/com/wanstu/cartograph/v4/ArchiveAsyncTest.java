package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;

public final class ArchiveAsyncTest{
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-archive-async-");
        try{
            Path regions=Files.createDirectory(root.resolve("region")),target=root.resolve("geo");
            byte[] nbt=SavedChunkSurfaceTest.fixture();
            ArchiveReconcilerTest.write(regions.resolve("r.-1.0.mca"),nbt);
            var world=new WorldGeography(target,2,8,4*1024*1024,4*1024*1024);
            var dirty=new SavedDirtyIndex(target);var gate=new LiveArchiveGate();
            var expected=ArchiveReconcilerTest.map(SavedChunkSurface.decode(nbt,-2,3,-16,16));
            var jobs=new ArrayDeque<Runnable>();
            Executor delayed=jobs::add;
            try(var archive=ArchiveReconcilerTest.open(regions,target)){
                var first=archive.stepAsync(world,dirty,gate,16,delayed);
                check(!first.discovered()&&first.committed()==0&&jobs.size()==1,"prepare returns without running worker");
                check(archive.stepAsync(world,dirty,gate,16,delayed).committed()==0&&jobs.size()==1,"no duplicate in flight");
                check(world.chunkPageRevision(-2,3)==0,"world is readable while decode is pending");
                gate.loaded(-2,3);
                jobs.remove().run();
                var skipped=archive.stepAsync(world,dirty,gate,16,delayed);
                check(skipped.committed()==0&&dirty.size()==1,"loaded chunk invalidates async candidate");
                gate.unloaded(-2,3);
                archive.stepAsync(world,dirty,gate,16,delayed);
                check(jobs.size()==1,"retry after unload");
                jobs.remove().run();
                var committed=archive.stepAsync(world,dirty,gate,16,delayed);
                check(committed.committed()==1&&dirty.size()==0&&world.matchesChunk(-2,3,expected),"durable retry");
            }
            Path target2=root.resolve("geo2");
            var world2=new WorldGeography(target2,2,8,4*1024*1024,4*1024*1024);
            var dirty2=new SavedDirtyIndex(target2);var gate2=new LiveArchiveGate();
            try(var archive=ArchiveReconcilerTest.open(regions,target2)){
                archive.stepAsync(world2,dirty2,gate2,16,delayed);
                check(jobs.size()==1,"new async work");
                // Live write runs on the same IO owner while the decoder is pending.
                var live=expected.clone();
                live[0]=Entry.leaf(live[0].feature(),-9,-9,0,1,2,3);
                var id=RegionShard.Id.ofChunk(-2,3);
                world2.ensureShard(id);
                world2.updateChunks(id,List.of(new DiskGeographicPyramid.ChunkSnapshot(-2,3,live)));
                gate2.committed(-2,3);
                jobs.remove().run();
                var conflict=archive.stepAsync(world2,dirty2,gate2,16,delayed);
                check(conflict.protectedConflicts()==1&&world2.matchesChunk(-2,3,live)&&dirty2.size()==1,"live authority survives async decode");
            }
            Path target3=root.resolve("geo3");
            var world3=new WorldGeography(target3,2,8,4*1024*1024,4*1024*1024);
            var dirty3=new SavedDirtyIndex(target3);var gate3=new LiveArchiveGate();
            try(var archive=ArchiveReconcilerTest.open(regions,target3)){
                archive.stepAsync(world3,dirty3,gate3,16,delayed);
                check(jobs.size()==1,"pending on close");
            }
            check(gate3.begin(-2,3),"close releases reservation");gate3.end(-2,3);
            jobs.remove().run();
            check(world3.chunkPageRevision(-2,3)==0,"cancelled work cannot commit");
            try(var archive=ArchiveReconcilerTest.open(regions,target3)){
                Executor reject=r->{throw new RejectedExecutionException("test queue full");};
                archive.stepAsync(world3,dirty3,gate3,16,reject);
                var result=archive.stepAsync(world3,dirty3,gate3,16,reject);
                check(result.sourceErrors()==1&&dirty3.size()==1,"rejected decode remains retryable");
            }
            Path target4=root.resolve("geo4"),source=regions.resolve("r.-1.0.mca");
            var world4=new WorldGeography(target4,2,8,4*1024*1024,4*1024*1024);
            var dirty4=new SavedDirtyIndex(target4);var gate4=new LiveArchiveGate();
            var clock=new java.util.concurrent.atomic.AtomicLong();
            try(var archive=new ArchiveReconciler(regions,target4.resolve("source"),-16,16,
                    snap->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(snap)),null,()->{},clock::get)){
                archive.stepAsync(world4,dirty4,gate4,16,delayed);
                var modified=Files.getLastModifiedTime(source);
                Files.setLastModifiedTime(source,java.nio.file.attribute.FileTime.fromMillis(modified.toMillis()+5000));
                jobs.remove().run();
                var changed=archive.stepAsync(world4,dirty4,gate4,16,delayed);
                check(changed.committed()==0&&dirty4.size()==1&&changed.sourceErrors()==0&&changed.sourceChanges()==1,"changed region during decode retries");
                for(int i=0;i<50;i++){
                    var cooled=archive.stepAsync(world4,dirty4,gate4,16,delayed);
                    check(jobs.isEmpty()&&dirty4.size()==1&&cooled.sourceChanges()==1,"cooldown preserves durable work without decoding");
                }
                clock.set(TimeUnit.MILLISECONDS.toNanos(250));
                archive.stepAsync(world4,dirty4,gate4,16,delayed);jobs.remove().run();
                check(archive.stepAsync(world4,dirty4,gate4,16,delayed).committed()==1&&dirty4.size()==0,"changed region recovered");
            }
            var io=new WorldIoService(root.resolve("real-io"),1,16);
            try{
                WorldIoService.ArchiveProgress progress=null;
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
                do{
                    progress=io.archiveStep("minecraft:overworld",regions,-16,16,
                        snap->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(snap)),16).get(5,TimeUnit.SECONDS);
                    if(progress.committed()==1)break;
                    Thread.sleep(1);
                }while(System.nanoTime()<deadline);
                check(progress.committed()==1,"real executor durable archive");
                var page=io.read("minecraft:overworld",Key.of(new GeographicPyramid.Cell(0,-32,48))).get(5,TimeUnit.SECONDS);
                check(page.data().size()==255,"real IO read after archive");
            }finally{check(io.close(15,TimeUnit.SECONDS),"archive executor shutdown");}
            check(Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive()&&t.getName().equals("cartograph-v4-archive-decode")),"no decoder thread leak");
            System.out.println("PASS: nonblocking archive preparation, live reads and writes while pending, stale candidate rejection, retry, close, queue saturation and real executor");
        }finally{ScaleTest.delete(root);}
    }
}
