package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

public final class ArchiveResumeTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static void write(Path region,int rx,boolean uniform)throws Exception{
        byte[] nbt=SavedChunkSurfaceTest.fixture("minecraft:full",rx*32,0,uniform);
        int sectors=(nbt.length+5+4095)/4096;
        try(var out=new RandomAccessFile(region.toFile(),"rw")){
            out.setLength((2L+sectors)*4096);out.seek(0);out.writeInt((2<<8)|sectors);
            out.seek(4096);out.writeInt(123);out.seek(8192);out.writeInt(nbt.length+1);out.writeByte(3);out.write(nbt);
        }
    }
    static byte[] digest(Path p)throws Exception{return MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p));}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-archive-resume-");
        try{
            Path regions=Files.createDirectory(root.resolve("region")),target=root.resolve("geo");
            var paths=new ArrayList<Path>();
            for(int x=-4;x<4;x++){Path p=regions.resolve("r."+x+".0.mca");write(p,x,false);paths.add(p);}
            var world=new WorldGeography(target,2,8,4*1024*1024,4*1024*1024);
            var dirty=new SavedDirtyIndex(target);var gate=new LiveArchiveGate();
            try(var archive=ArchiveReconcilerTest.open(regions,target)){
                var p=archive.step(world,dirty,gate,1);
                check(p.committed()==1&&!p.discovered(),"partial first scan");
            }
            Path index=target.resolve("source"),hintFile=index.resolve("archive-order.cv4");
            var hint=new ArchiveResumeHint(index).snapshot();
            check(hint.size()==1&&Files.exists(hintFile),"partial ordering persisted");
            String visited=hint.iterator().next();Path modified=regions.resolve(visited);
            int rx=Integer.parseInt(visited.split("\\.")[1]);
            // Same slot/timestamp but different payload, must be reverified.
            write(modified,rx,true);
            Path added=regions.resolve("r.20.0.mca");write(added,20,false);paths.add(added);
            Map<Path,byte[]> before=new HashMap<>();for(var p:paths)before.put(p,digest(p));
            Set<Path> seen=new HashSet<>();
            boolean oldSeen=false;int max=0;
            try(var cursor=new SavedArchiveCursor(regions,hint)){
                for(int i=0;i<100;i++){
                    var s=cursor.step(2,1);max=Math.max(max,s.regionsOpened());
                    for(var c:s.candidates()){
                        check(seen.add(c.path()),"no repeated region candidate");
                        if(c.path().equals(modified))oldSeen=true;
                        else check(!oldSeen,"unvisited/new regions precede old");
                    }
                    if(s.exhausted())break;
                }
            }
            check(seen.equals(Set.copyOf(paths))&&max<=2,"all nine regions visited within budget");
            try(var archive=ArchiveReconcilerTest.open(regions,target)){
                var p=archive.step(world,dirty,gate,1);
                for(int i=0;p.committed()==0&&i<20;i++)p=archive.step(world,dirty,gate,1);
                check(p.committed()==1,"restart prioritizes unvisited");
                var prior=ArchiveReconcilerTest.map(SavedChunkSurface.decode(SavedChunkSurfaceTest.fixture("minecraft:full",rx*32,0,false),rx*32,0,-16,16));
                check(world.matchesChunk(rx*32,0,prior),"old region is not yet revisited");
                p=ArchiveReconcilerTest.drain(archive,world,dirty,gate);
                check(p.committed()==9&&p.sourceErrors()==0,"new regions and modified old region reconciled");
                var expected=ArchiveReconcilerTest.map(SavedChunkSurface.decode(SavedChunkSurfaceTest.fixture("minecraft:full",rx*32,0,true),rx*32,0,-16,16));
                check(world.matchesChunk(rx*32,0,expected),"offline change not lost");
            }
            check(!Files.exists(hintFile),"full discovery clears ordering hint");
            for(var p:paths)check(Arrays.equals(before.get(p),digest(p)),"source bytes unchanged");
            Files.writeString(hintFile,"CV4 archive order 1\n../../outside\n");
            check(new ArchiveResumeHint(index).snapshot().isEmpty(),"invalid hint fallback");
            Files.write(hintFile,new byte[ArchiveResumeHint.MAX_BYTES+1]);
            check(new ArchiveResumeHint(index).snapshot().isEmpty(),"oversized hint fallback");
            // Crash/partial write is harmless: missing terminator is ignored.
            Files.writeString(hintFile,"CV4 archive order 1\nr.0.0.mca");
            check(new ArchiveResumeHint(index).snapshot().isEmpty(),"partial hint fallback");
            System.out.println("PASS: persisted partial scan, new-region priority, full nine-region revisit, offline same-header change, source SHA-256 unchanged, invalid hint fallback");
        }finally{ScaleTest.delete(root);}
    }
}
