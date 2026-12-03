package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class ArchiveFocusBatchTest {
    private static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    private record Run(Map<Key,List<Entry>> pages,long batches,long chunks,long first,long total){}
    private static Run run(Path regions,Path root,int continuation,int rx,int rz,int minY,int height)throws Exception{
        int x=rx*32,z=rz*32;
        var world=new WorldGeography(root.resolve("world"),4,32,32L*1024*1024,32L*1024*1024);
        var dirty=new SavedDirtyIndex(root.resolve("dirty"));
        var gate=new LiveArchiveGate();
        var structures=new StructureIndex(root.resolve("structures"));
        var focus=new ArchiveFocus(x+16,z+16,x,z,x+31,z+31);
        var executor=Executors.newFixedThreadPool(2);
        long start=System.nanoTime(),first=0;
        ArchiveReconciler.FocusTiming timing;
        try(var a=new ArchiveReconciler(regions,root.resolve("source"),minY,height,
                s->FreshRegionBuilder.Columns.fromEntries(ArchiveBatchProbe.map(s)),structures,()->{})){
            for(int i=0;i<2048&&!a.focusExhausted(focus);i++){
                var ready=a.startFocused(world,dirty,gate,focus,executor,continuation);
                if(ready!=null){
                    ready.get(20,TimeUnit.SECONDS);
                    a.finishFocused(world,dirty);
                    if(first==0&&a.focusTiming().chunks()>0){
                        first=System.nanoTime()-start;
                        check(a.focusTiming().chunks()<=32,"first visible batch must be small");
                    }
                }
            }
            check(a.focusExhausted(focus),"focus exhausted");
            check(a.progress(dirty).sourceErrors()==0,"no source errors");
            timing=a.focusTiming();
        }finally{executor.shutdown();check(executor.awaitTermination(20,TimeUnit.SECONDS),"decode shutdown");}
        long total=System.nanoTime()-start;
        var pages=new HashMap<Key,List<Entry>>();
        for(int lod=0;lod<=10;lod++){
            int span=2<<lod;
            for(int pz=Math.floorDiv(z,span);pz<=Math.floorDiv(z+31,span);pz++)
                for(int px=Math.floorDiv(x,span);px<=Math.floorDiv(x+31,span);px++){
                    var k=new Key(lod,px,pz);var p=world.read(k).data();
                    var entries=new ArrayList<Entry>(1024);
                    for(int slot=0;slot<1024;slot++)entries.add(p.entryAt(slot));
                    pages.put(k,entries);
                }
        }
        System.out.printf(Locale.ROOT,"batch=%d chunks=%d batches=%d firstMs=%.1f totalMs=%.1f prepareMs=%.1f decodeWaitMs=%.1f finishMs=%.1f pages=%d%n",
            continuation,timing.chunks(),timing.batches(),first/1e6,total/1e6,
            timing.prepareNanos()/1e6,timing.decodeWaitNanos()/1e6,timing.finishNanos()/1e6,pages.size());
        return new Run(pages,timing.batches(),timing.chunks(),first,total);
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("cv4-focus-batch-");
        try{
            var regions=Files.createDirectory(root.resolve("region"));
            int rx=0,rz=0,minY=-16,height=16;
            if(args.length==0)ArchiveBurstTest.fixture(regions.resolve("r.0.0.mca"),256);
            else{
                var source=Path.of(args[0]);var parts=source.getFileName().toString().split("\\.");
                rx=Integer.parseInt(parts[1]);rz=Integer.parseInt(parts[2]);minY=-64;height=384;
                Files.copy(source,regions.resolve(source.getFileName()));
            }
            var a=run(regions,root.resolve("base"),32,rx,rz,minY,height);
            var b=run(regions,root.resolve("candidate"),96,rx,rz,minY,height);
            check(a.chunks>0&&a.chunks==b.chunks,"same committed count");
            check(a.pages.equals(b.pages),"all LOD page entries equal");
            check(b.batches<a.batches,"fewer nonempty batches");
            if(args.length==0)check(a.chunks==256,"all fixture chunks");
            System.out.println("PASS: small first batch, fewer continuation batches, identical LOD0-10 entries");
        }finally{ArchiveBatchProbe.delete(root);}
    }
}
