package com.wanstu.cartograph.v4;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Best-effort bounded scan of region names, never reads or creates world chunks.
 * Normal reconciliation remains the authoritative discovery path. */
final class ColdShardCursor implements AutoCloseable{
    private DirectoryStream<Path> stream;
    private Iterator<Path> files;
    private boolean exhausted;
    private final LinkedHashSet<RegionShard.Id> recent=new LinkedHashSet<>();
    RegionShard.Id next(Path regions,WorldGeography world)throws IOException{
        if(exhausted)return null;
        if(stream==null){
            if(Files.notExists(regions)){exhausted=true;return null;}
            stream=Files.newDirectoryStream(regions,"r.*.mca");files=stream.iterator();
        }
        try{
            for(int i=0;i<32;i++){
                if(!files.hasNext()){close();return null;}
                Path p=files.next();String[] parts=p.getFileName().toString().split("\\.");
                if(parts.length!=4)continue;
                int x,z;
                try{x=Integer.parseInt(parts[1]);z=Integer.parseInt(parts[2]);}
                catch(NumberFormatException ex){continue;}
                if(!p.getFileName().toString().equals("r."+x+"."+z+".mca")||
                    Math.abs((long)x)>58594||Math.abs((long)z)>58594||!Files.isRegularFile(p)||Files.size(p)<8192)continue;
                var id=new RegionShard.Id(Math.floorDiv(x,2),Math.floorDiv(z,2));
                if(!recent.add(id))continue;
                if(recent.size()>256){var it=recent.iterator();it.next();it.remove();}
                if(!world.hasShard(id))return id;
            }
            return null;
        }catch(DirectoryIteratorException ex){throw ex.getCause();}
    }
    @Override public void close()throws IOException{
        exhausted=true;
        if(stream!=null){try{stream.close();}finally{stream=null;files=null;}}
        recent.clear();
    }
}
