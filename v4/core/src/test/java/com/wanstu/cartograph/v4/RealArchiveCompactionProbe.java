package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;

/** Maintenance on an independent, disposable geography copy.
 * Deliberately low reclaim threshold exercises compaction on small real shards. */
public final class RealArchiveCompactionProbe {
    public static void main(String[] args)throws Exception{
        if(args.length!=1)throw new IllegalArgumentException("disposable geography dimension copy");
        Path root=Path.of(args[0]).toRealPath();
        long before=0,after=0;int compacted=0,shards=0,slices=0;
        try(var files=Files.list(root)){
            for(Path dir:files.filter(p->p.getFileName().toString().matches("shard\\.-?\\d+\\.-?\\d+")).sorted().toList()){
                Path log=dir.resolve("pages.cv4log");
                long initial=Files.size(log);before+=initial;shards++;
                var store=new RegionPageStore(dir,4,2L*1024*1024);
                int n=0;boolean published=false;
                do{
                    var result=store.compactSlice(1,32L*1024*1024,64L*1024,16);
                    n++;slices++;
                    if(result.compacted()){published=true;compacted++;break;}
                    if(!Files.exists(dir.resolve(".compact-sliced.tmp")))break;
                    if(Files.size(log)!=initial||n>10000)throw new AssertionError("invalid private stage "+dir);
                }while(true);
                long end=Files.size(log);after+=end;
                if(published&&end>=initial)throw new AssertionError("compaction did not reclaim history");
                var reopened=new RegionPageStore(dir,4,2L*1024*1024);
                if(published&&reopened.startupScanBytes()!=0)throw new AssertionError("checkpoint failed "+dir);
                System.out.printf("%s bytes=%d->%d slices=%d compacted=%s%n",dir.getFileName(),initial,end,n,published);
            }
        }
        if(compacted==0||before<=after)throw new AssertionError("no history reclaimed");
        System.out.printf("PASS shards=%d compacted=%d slices=%d before=%d after=%d reclaimed=%d%n",shards,compacted,slices,before,after,before-after);
    }
}
