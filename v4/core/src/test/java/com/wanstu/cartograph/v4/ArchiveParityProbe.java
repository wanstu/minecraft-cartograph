package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Canonical digest of all decoded columns and structure facts, separate from timing. */
public final class ArchiveParityProbe {
    public static void main(String[] args)throws Exception{
        boolean frozen=args.length>1&&args[1].equals("frozen"),direct=args.length>1&&args[1].equals("direct"); List<Path> paths;
        try(var files=Files.list(Path.of(args[0]))){paths=files.filter(p->p.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).sorted().toList();}
        var digest=MessageDigest.getInstance("SHA-256");long chunks=0,proto=0,columns=0;
        try(var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest))){
            for(var path:paths){
                String[] p=path.getFileName().toString().split("\\.");
                try(var r=new AnvilRegionReader(path,Integer.parseInt(p[1]),Integer.parseInt(p[2]))){
                    for(var c:r.discover()){
                        SavedChunkSurface.Snapshot s;
                        try{s=direct?r.loadFrozenSurface(c,-64,384):SavedChunkSurface.decode((frozen?r.loadFrozen(c):r.load(c)).nbt(),c.x(),c.z(),-64,384);}
                        catch(SavedChunkSurface.NotFullyGeneratedException ex){proto++;continue;}
                        chunks++;out.writeInt(s.x());out.writeInt(s.z());out.writeInt(s.dataVersion());
                        for(var col:s.columns()){
                            out.writeBoolean(col!=null);
                            if(col!=null){columns++;out.writeUTF(col.material());out.writeUTF(col.biome());out.writeInt(col.surfaceY());out.writeInt(col.reliefY());out.writeInt(col.oceanFloorY());}
                        }
                        var starts=s.starts().stream().map(Object::toString).sorted().toList();
                        out.writeInt(starts.size());for(var v:starts)out.writeUTF(v);
                    }
                }
            }
        }
        System.out.printf(Locale.ROOT,"chunks=%d proto=%d columns=%d sha256=%s%n",chunks,proto,columns,HexFormat.of().formatHex(digest.digest()));
    }
}