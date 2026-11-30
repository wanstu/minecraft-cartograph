package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;
import static com.wanstu.cartograph.v4.CapturePump.*;

public final class LiveColumnPatchTest {
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    static void drain(CapturePump pump,ActiveChunkScheduler scheduler)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        while(scheduler.metrics().queuedDirty()!=0||pump.metrics().active()!=0||pump.metrics().outstanding()!=0){
            if(System.nanoTime()>deadline)throw new AssertionError("capture timeout");
            pump.tick(TimeUnit.MILLISECONDS.toNanos(100),256,1);
            Thread.sleep(1);
        }
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-live-column-patch-");
        try{
            var feature=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
            Entry a=Entry.leaf(feature,70,68,0,10,20,30);
            Entry b=Entry.leaf(feature,85,83,0,100,200,300);
            Entry[] live=new Entry[256];Arrays.fill(live,a);
            String dimension="minecraft:overworld";
            var io=new WorldIoService(root.resolve("patch"),1,16);
            var oracle=new WorldIoService(root.resolve("oracle"),1,16);
            try{
                var scheduler=new ActiveChunkScheduler(t->new Capture(){
                    public Entry column(int i){return live[i];}
                    public boolean valid(){return true;}
                },12000,1,8);
                var masks=new ArrayList<BitSet>();
                var pump=new CapturePump(scheduler,(x,z,cols,mask)->{
                    masks.add(mask==null?null:(BitSet)mask.clone());
                    return io.write(dimension,x,z,cols,null,mask);
                },2);
                int x=-1,z=1;
                scheduler.loadedObserved(x,z);drain(pump,scheduler);
                check(pump.metrics().sampledColumns()==256&&masks.getFirst()==null,"initial full capture");
                // A nearby chunk shares the L0 page. It must not be modified.
                Entry[] sibling=new Entry[256];Arrays.fill(sibling,b);
                io.write(dimension,-2,z,sibling).get(10,TimeUnit.SECONDS);
                oracle.write(dimension,-2,z,sibling).get(10,TimeUnit.SECONDS);
                live[19]=b;live[230]=null;
                scheduler.surfaceChanged(x,z,19);scheduler.surfaceChanged(x,z,230);
                for(int i=0;i<1000;i++)scheduler.surfaceChanged(x,z,19);
                scheduler.advance(1);drain(pump,scheduler);
                check(pump.metrics().sampledColumns()==258&&masks.getLast().cardinality()==2,"two-column patch, repeated events coalesced");
                oracle.write(dimension,x,z,live).get(10,TimeUnit.SECONDS);
                for(int lod=0;lod<=10;lod++){
                    Key key=Key.of(new GeographicPyramid.Cell(lod,Math.floorDiv(x*16,1<<lod),Math.floorDiv(z*16,1<<lod)));
                    var actual=io.read(dimension,key).get(10,TimeUnit.SECONDS).data();
                    var full=oracle.read(dimension,key).get(10,TimeUnit.SECONDS).data();
                    for(int i=0;i<1024;i++)check(Objects.equals(actual.entryAt(i),full.entryAt(i)),"exact LOD "+lod+" slot "+i);
                }
                // Save fallback, uncertain changes, and new session/unload remain full captures.
                scheduler.surfaceChanged(x,z,19);scheduler.savedObserved(x,z);
                scheduler.advance(2);drain(pump,scheduler);
                check(masks.getLast()==null&&pump.metrics().sampledColumns()==514,"save during patch promotes full verification");
                scheduler.surfaceChanged(x,z,2);scheduler.advance(3);
                var ticket=scheduler.poll();check(scheduler.columns(ticket).get(2),"precise reserved column");
                scheduler.surfaceChanged(x,z,3);
                check(!scheduler.current(ticket),"stale patch invalidated");
                scheduler.finish(ticket,Outcome.COMMITTED);
                scheduler.advance(4);var retry=scheduler.poll();
                check(scheduler.columns(retry).get(2)&&scheduler.columns(retry).get(3),"stale receipt retains both mutations");
                scheduler.finish(retry,Outcome.RETRY);
                scheduler.advance(5);drain(pump,scheduler);
                check(masks.getLast()==null,"failed patch falls back to full");
                scheduler.unloaded(x,z);scheduler.loadedObserved(x,z);
                scheduler.surfaceChanged(x,z,7);drain(pump,scheduler);
                check(masks.getLast()==null,"new active lifetime requires full baseline before patches");
                System.out.println("PASS: 2 vs 256 sampled columns, exact 11 LODs incl. deletion and sibling, save fallback, stale union and retry");
            }finally{
                check(io.close(15,TimeUnit.SECONDS),"patch close");
                check(oracle.close(15,TimeUnit.SECONDS),"oracle close");
            }
        }finally{ScaleTest.delete(root);}
    }
}
