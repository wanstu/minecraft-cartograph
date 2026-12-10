package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Acceptance for the archive scheduler, using a fixed real saved-world copy
 * and the test mapper (not the Minecraft registry/material-color adapter).
 * Output geography must be an isolated copy: the mapper may rewrite cached facts. */
public final class FrozenArchiveConvergenceProbe {
    private static final String DIM="minecraft:overworld";
    private static final String DIRECTORY="6d696e6563726166743a6f766572776f726c64";
    private record Census(Set<Long> full,long covered,long proto) {}
    private static Map<String,String> hashes(Path root)throws Exception{
        var result=new TreeMap<String,String>();
        try(var paths=Files.list(root)){
            for(var path:paths.filter(Files::isRegularFile).toList()){
                var digest=MessageDigest.getInstance("SHA-256");
                try(var in=Files.newInputStream(path)){
                    var bytes=new byte[65536];int n;
                    while((n=in.read(bytes))!=-1)digest.update(bytes,0,n);
                }
                result.put(path.getFileName().toString(),HexFormat.of().formatHex(digest.digest()));
            }
        }
        return result;
    }
    private static Census census(Path regions,Path geo)throws Exception{
        var world=new WorldGeography(geo,16,128,64L<<20,128L<<20);
        var full=new HashSet<Long>();long covered=0,proto=0;
        try(var paths=Files.list(regions)){
            for(var path:paths.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList()){
                var parts=path.getFileName().toString().split("\\.");
                try(var reader=new AnvilRegionReader(path,Integer.parseInt(parts[1]),Integer.parseInt(parts[2]))){
                    for(var c:reader.discover()){
                        try{reader.loadFrozenSurface(c,-64,384);}
                        catch(SavedChunkSurface.NotFullyGeneratedException e){proto++;continue;}
                        long key=((long)c.x()<<32)|(c.z()&0xffffffffL);
                        if(!full.add(key))throw new IllegalStateException("Duplicate source coordinate");
                        if(world.hasCompleteChunk(c.x(),c.z()))covered++;
                    }
                }
            }
        }
        return new Census(Set.copyOf(full),covered,proto);
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("frozen region directory, isolated geography root");
        Path regions=Path.of(args[0]).toRealPath(),root=Path.of(args[1]).toRealPath();
        if(root.startsWith(regions)||regions.startsWith(root)||!Files.isRegularFile(root.resolve(".disposable-convergence-qa")))
            throw new IllegalArgumentException("Independent marked geography copy required");
        Path geo=root.resolve(DIRECTORY);
        if(!Files.isDirectory(geo))throw new IllegalArgumentException("Expected copied Overworld geography");
        var hashes=hashes(regions);var before=census(regions,geo);
        System.out.printf("BEFORE full=%d covered=%d missing=%d proto=%d%n",before.full.size(),before.covered,before.full.size()-before.covered,before.proto);
        var io=new WorldIoService(root,2,128);
        WorldIoService.ArchiveProgress p=null;
        long start=System.nanoTime();
        try{
            for(int i=0;i<2000;i++){
                p=io.archiveAutoBurst(DIM,regions,-64,384,LiveShardBootstrapTest.MAPPER,32).get(30,TimeUnit.SECONDS);
                if(i%25==0)System.out.println("TURN "+i+" "+p);
                if(p.sourceErrors()!=0)throw new IllegalStateException("Source errors: "+p);
                if(p.discovered()&&p.pending()<=p.waitingProto()&&p.waitingActive()==0)break;
                if(System.nanoTime()-start>TimeUnit.MINUTES.toNanos(5))throw new IllegalStateException("Convergence deadline: "+p);
            }
            if(p==null||!p.discovered()||p.pending()>p.waitingProto()||p.waitingActive()!=0)throw new IllegalStateException("Archive not settled: "+p);
        }finally{if(!io.close(30,TimeUnit.SECONDS))throw new IllegalStateException("Close failed");}
        var after=census(regions,geo);
        if(!hashes.equals(hashes(regions))||!before.full.equals(after.full)||before.proto!=after.proto)throw new IllegalStateException("Frozen source changed");
        System.out.printf("AFTER full=%d covered=%d missing=%d proto=%d elapsedMs=%d%n",after.full.size(),after.covered,after.full.size()-after.covered,after.proto,(System.nanoTime()-start)/1_000_000);
        if(after.full.isEmpty()||after.covered!=after.full.size())throw new IllegalStateException("Coverage gate failed: "+p);
        System.out.println("PASS fixed source, complete persisted LOD0 coverage; test mapper only");
    }
}
