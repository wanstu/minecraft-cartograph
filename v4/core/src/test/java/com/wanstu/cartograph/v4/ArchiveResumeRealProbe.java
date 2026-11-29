package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;

/** Read-only real region-header discovery comparison; no decoding or world writes. */
public final class ArchiveResumeRealProbe{
    record Scan(Map<String,BitSet> slots,Set<String> regions,Set<String> failures,long candidates,long steps,long nanos){}
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static Scan scan(Path root,Set<String> hint,int stopRegions)throws Exception{
        var slots=new HashMap<String,BitSet>();
        var enumerated=new LinkedHashSet<String>();
        var failures=new TreeSet<String>();
        long candidates=0,steps=0,start=System.nanoTime();
        boolean revisiting=false;
        try(var cursor=new SavedArchiveCursor(root,hint)){
            while(true){
                var step=cursor.step(1,1024);steps++;
                check(step.regionsOpened()<=1&&step.candidates().size()<=1024,"step budget");
                for(var c:step.candidates()){
                    String name=c.path().getFileName().toString();
                    if(hint.contains(name))revisiting=true;
                    else check(!revisiting,"unvisited candidate after revisit began");
                    var bits=slots.computeIfAbsent(name,k->new BitSet(1024));
                    int i=Math.floorMod(c.chunk().z(),32)*32+Math.floorMod(c.chunk().x(),32);
                    check(!bits.get(i),"duplicate candidate "+name+":"+i);
                    bits.set(i);candidates++;
                }
                for(var p:step.enumeratedRegions()){
                    String name=p.getFileName().toString();
                    check(enumerated.add(name),"duplicate region "+name);
                }
                for(var p:step.failedRegions())failures.add(p.getFileName().toString());
                if(step.exhausted()||enumerated.size()>=stopRegions)break;
            }
        }
        return new Scan(slots,enumerated,failures,candidates,steps,System.nanoTime()-start);
    }
    public static void main(String[] args)throws Exception{
        Path regions=Path.of(args[0]).toRealPath();
        int stop=Integer.parseInt(args[1]);
        check(stop>0&&stop<=ArchiveResumeHint.LIMIT,"interruption budget");
        Path target=Files.createTempDirectory("cv4-real-resume-");
        try{
            var partial=scan(regions,Set.of(),stop);
            check(partial.regions.size()==stop,"not enough source regions");
            var writer=new ArchiveResumeHint(target);
            writer.enumerated(partial.regions.stream().map(regions::resolve).toList());writer.flush();
            var persisted=new ArchiveResumeHint(target).snapshot();
            check(persisted.equals(partial.regions),"durable hint round trip");
            var resumedPrefix=scan(regions,persisted,stop);
            check(Collections.disjoint(resumedPrefix.regions,persisted),"restarted prefix entirely unvisited");
            check(resumedPrefix.candidates>0,"new candidate progress");
            var baseline=scan(regions,Set.of(),Integer.MAX_VALUE);
            var resumed=scan(regions,persisted,Integer.MAX_VALUE);
            check(baseline.slots.equals(resumed.slots)&&baseline.regions.equals(resumed.regions)
                &&baseline.failures.equals(resumed.failures),"full resumed scan differs from baseline");
            System.out.printf(Locale.ROOT,
                "PASS: interruptedRegions=%d priorCandidates=%d resumedNewRegions=%d resumedNewCandidates=%d repeatedPrefixRegions=0 fullRegions=%d fullCandidates=%d failedHeaders=%d baselineSteps=%d resumedSteps=%d baselineMs=%.1f resumedMs=%.1f%n",
                partial.regions.size(),partial.candidates,resumedPrefix.regions.size(),resumedPrefix.candidates,
                baseline.regions.size(),baseline.candidates,baseline.failures.size(),baseline.steps,resumed.steps,baseline.nanos/1e6,resumed.nanos/1e6);
            System.out.println("Failed headers (both passes): "+baseline.failures);
        }finally{ScaleTest.delete(target);}
    }
}
