package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Optional bounded discovery ordering hint. Never certifies source content,
 * acknowledges work, or excludes a region from eventual verification. */
final class ArchiveResumeHint{
    static final int LIMIT=8192,MAX_BYTES=LIMIT*40+64;
    private static final String HEADER="CV4 archive order 1";
    private final Path file;
    private final LinkedHashSet<String> names=new LinkedHashSet<>();
    private int changes;
    ArchiveResumeHint(Path index){
        file=index.resolve("archive-order.cv4");
        try(var in=Files.newInputStream(file)){
            byte[] data=in.readNBytes(MAX_BYTES+1);
            if(data.length>MAX_BYTES)return;
            var lines=new String(data,StandardCharsets.UTF_8).split("\n",-1);
            if(lines.length<2||!lines[0].equals(HEADER)||!lines[lines.length-1].isEmpty()||lines.length>LIMIT+2)return;
            for(int i=1;i<lines.length-1;i++){
                if(!canonical(lines[i])){names.clear();return;}
                names.add(lines[i]);
            }
        }catch(IOException ignored){names.clear();}
    }
    private static boolean canonical(String name){
        var parts=name.split("\\.");
        if(parts.length!=4||!parts[0].equals("r")||!parts[3].equals("mca"))return false;
        try{
            int x=Integer.parseInt(parts[1]),z=Integer.parseInt(parts[2]);
            return x>=Integer.MIN_VALUE/32&&x<=Integer.MAX_VALUE/32&&z>=Integer.MIN_VALUE/32&&z<=Integer.MAX_VALUE/32&&name.equals("r."+x+"."+z+".mca");
        }catch(NumberFormatException e){return false;}
    }
    Set<String> snapshot(){return Set.copyOf(names);}
    void enumerated(Collection<Path> paths){
        for(Path path:paths){
            String name=path.getFileName().toString();
            if(!canonical(name))continue;
            if(names.add(name)){
                changes++;
                if(names.size()>LIMIT)names.removeFirst();
            }
        }
        if(changes>=16)flush();
    }
    void clear(){
        names.clear();changes=0;
        try{Files.deleteIfExists(file);}catch(IOException ignored){}
    }
    void flush(){
        if(changes==0)return;
        Path tmp=null;
        try{
            tmp=Files.createTempFile(file.getParent(),".archive-order-",".tmp");
            byte[] data=(HEADER+"\n"+String.join("\n",names)+"\n").getBytes(StandardCharsets.UTF_8);
            try(var out=new RandomAccessFile(tmp.toFile(),"rw")){out.write(data);out.getChannel().force(true);}
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            changes=0;
        }catch(IOException ignored){
            // Optional hint failure must never fail durable geographic IO.
            changes=0;
        }finally{if(tmp!=null)try{Files.deleteIfExists(tmp);}catch(IOException ignored){}}
    }
}
