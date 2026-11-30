package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;

public final class ArchiveProtoWaitTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-proto-wait-");
        try{
            Path regions=Files.createDirectory(root.resolve("region")),target=root.resolve("geo");
            Path file=regions.resolve("r.-1.0.mca");
            byte[] proto=SavedChunkSurfaceTest.fixture("minecraft:initialize_light");
            byte[] full=SavedChunkSurfaceTest.fixture();
            ArchiveReconcilerTest.write(file,proto);
            var world=new WorldGeography(target,2,8,4*1024*1024,4*1024*1024);
            var dirty=new SavedDirtyIndex(target);var gate=new LiveArchiveGate();
            var clock=new AtomicLong(0);
            Position pos=new Position(-2,3);
            var original=dirty.mark(List.of(pos)).getFirst();
            try(var archive=new ArchiveReconciler(regions,target.resolve("source"),-16,16,
                    s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s)),null,()->{},clock::get)){
                var p=ArchiveReconcilerTest.drain(archive,world,dirty,gate);
                check(p.pending()==1&&p.waitingProto()==1&&p.waitingActive()==0&&p.committed()==0,"proto parked without ack");
                long deferred=p.deferred(),flushes=dirty.flushes();
                for(int i=0;i<1000;i++){
                    clock.set(TimeUnit.MILLISECONDS.toNanos(i*50L));
                    p=archive.step(world,dirty,gate,16);
                    check(p.deferred()==deferred&&p.pending()==1&&p.waitingProto()==1,"no repeated proto reads");
                }
                check(dirty.flushes()==flushes&&dirty.current(original),"durable token unchanged");
                var reopened=new SavedDirtyIndex(target);
                check(reopened.current(original)&&reopened.peek(1).size()==1,"restart conservatively retries");
                long initialDecodes=p.protoDecoded(),initialReuses=p.protoReused();
                check(initialDecodes==1,"one initial decode");
                // Keep the same compressed bytes over ten retry intervals.
                // New discovery retries must not replace or wake this token.
                for(int i=1;i<=10;i++){
                    dirty.markMissing(List.of(pos,pos));
                    check(dirty.current(original)&&dirty.waitingProto()==1,"discovery preserves sleeping handoff");
                    clock.set(TimeUnit.SECONDS.toNanos(i*60L));
                    p=archive.step(world,dirty,gate,16);
                    check(p.protoDecoded()==initialDecodes&&p.protoReused()==initialReuses+i&&p.waitingProto()==1,"unchanged proto skips decode");
                }
                check(dirty.flushes()==flushes&&dirty.current(original),"no duplicate durable writes");
                // Header timestamp and slot remain the same, but payload changes.
                ArchiveReconcilerTest.write(file,full);
                clock.set(TimeUnit.SECONDS.toNanos(660));
                p=archive.step(world,dirty,gate,16);
                check(p.pending()==0&&p.waitingProto()==0&&p.committed()==1&&p.sourceErrors()==0,"generated source collected after deadline");
                check(world.matchesChunk(-2,3,ArchiveReconcilerTest.map(SavedChunkSurface.decode(full,-2,3,-16,16))),"exact terrain recovery");
                check(new SavedDirtyIndex(target).size()==0,"durable ack only after full commit");
            }
            // Cross-session negative cache is exact and never clears durable work.
            Path restartIndex=target.resolve("restart-negative");
            ArchiveReconcilerTest.write(file,proto);
            var token=dirty.mark(List.of(pos)).getFirst();
            clock.set(0);
            try(var archive=new ArchiveReconciler(regions,restartIndex,-16,16,
                    s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s)),null,()->{},clock::get)){
                var p=ArchiveReconcilerTest.drain(archive,world,dirty,gate);
                check(p.protoDecoded()==1&&dirty.current(token),"initial persisted classification");
            }
            var reopenedDirty=new SavedDirtyIndex(target);
            try(var archive=new ArchiveReconciler(regions,restartIndex,-16,16,
                    s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s)),null,()->{},clock::get)){
                var p=ArchiveReconcilerTest.drain(archive,world,reopenedDirty,new LiveArchiveGate());
                check(p.protoDecoded()==0&&p.protoReused()>0&&p.waitingProto()==1
                    &&reopenedDirty.current(token),"restart skips exact proto decode but retains durable work");
            }
            // Damage derived index. A CRC miss must force real decoding again.
            Path negative=restartIndex.resolve("proto-status-v1--16-16/r.-1.0.cv4src");
            byte[] damaged=Files.readAllBytes(negative);damaged[damaged.length-1]^=1;Files.write(negative,damaged);
            reopenedDirty=new SavedDirtyIndex(target);
            try(var archive=new ArchiveReconciler(regions,restartIndex,-16,16,
                    s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s)),null,()->{},clock::get)){
                var p=ArchiveReconcilerTest.drain(archive,world,reopenedDirty,new LiveArchiveGate());
                check(p.protoDecoded()==1&&reopenedDirty.current(token),"damaged cache reclassifies");
            }
            ArchiveReconcilerTest.write(file,full);
            reopenedDirty=new SavedDirtyIndex(target);
            try(var archive=new ArchiveReconciler(regions,restartIndex,-16,16,
                    s->FreshRegionBuilder.Columns.fromEntries(ArchiveReconcilerTest.map(s)),null,()->{},clock::get)){
                var p=ArchiveReconcilerTest.drain(archive,world,reopenedDirty,new LiveArchiveGate());
                check(p.protoReused()==0&&p.pending()==0&&p.sourceErrors()==0
                    &&world.matchesChunk(-2,3,ArchiveReconcilerTest.map(SavedChunkSurface.decode(full,-2,3,-16,16))),
                    "changed payload after restart is not excluded");
            }
            dirty=new SavedDirtyIndex(target);
            // New handoff supersedes a sleeping token immediately.
            var a=dirty.mark(List.of(pos)).getFirst();check(dirty.waitProto(a,0),"park");
            var b=dirty.mark(List.of(pos)).getFirst();
            check(!dirty.current(a)&&dirty.current(b)&&dirty.waitingProto()==0&&dirty.peek(1).equals(List.of(b)),"new mark wakes with fresh token");
            check(!dirty.acknowledge(a)&&dirty.current(b),"old token cannot acknowledge");
            check(dirty.waitProto(b,0)&&dirty.acknowledge(b)&&dirty.size()==0,"ack clears parked token");
            // A genuine new discovery retry gets a durable token, but a
            // duplicate retry never supersedes active or runnable work.
            dirty.markMissing(List.of(pos,pos));
            var first=dirty.peek(1).getFirst();long before=dirty.flushes();
            dirty.markMissing(List.of(pos));
            check(dirty.current(first)&&dirty.flushes()==before,"duplicate runnable retry");
            dirty.park(first);dirty.markMissing(List.of(pos));
            check(dirty.waitingActive()==1&&dirty.current(first)&&dirty.flushes()==before,"active wait preserved");
            dirty.wake(pos);check(dirty.acknowledge(first),"wake original token");
            // Bounded admission and wake budget; no loss on saturation.
            for(int i=0;i<4097;i+=256){
                var positions=new ArrayList<Position>();
                for(int j=i;j<Math.min(i+256,4097);j++)positions.add(new Position(j,100));
                for(var w:dirty.mark(positions))
                    check(dirty.waitProto(w,0)==(w.position().x()<4096),"bounded proto wait");
            }
            check(dirty.size()==4097&&dirty.waitingProto()==4096&&dirty.peek(1).size()==1,"saturation stays runnable");
            dirty.wakeProto(TimeUnit.SECONDS.toNanos(60),32);
            check(dirty.size()==4097&&dirty.waitingProto()==4064&&dirty.peek(256).size()==33,"bounded wake");
            check(new SavedDirtyIndex(target).size()==4097,"all durable tokens retained");
            System.out.println("PASS: 1000 idle steps zero reads/flushes; ten unchanged proto rechecks zero decodes; changed payload recovers full terrain; duplicate retry preserves token; restart/new-token safety; 4096 bounded waits and 32 wake budget");
        }finally{ScaleTest.delete(root);}
    }
}
