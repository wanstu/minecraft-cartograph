package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.RegionPageStore.*;

public final class PageCompactionTest {
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static final Key A=new Key(0,-1,0),B=new Key(0,0,0),C=new Key(10,-1,0);
    static final FeatureDictionary.Feature STONE=new FeatureDictionary.Feature("minecraft:stone","minecraft:plains",FeatureDictionary.Terrain.ROCK);
    static Page page(Key k,long revision,int height){
        var entry=Entry.leaf(STONE,height,height,0,15000,15000,15000);
        return new Page(k,revision,Map.of(0,entry));
    }
    static void verify(RegionPageStore s,Page a,Page b)throws IOException{
        check(s.read(A).equals(a)&&s.read(B).equals(b),"latest pages and revisions preserved");
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cartograph-compaction-");
        try{
            var store=new RegionPageStore(root,4);
            Page a=null,b=page(B,1,50);
            store.writeBatch(List.of(b));store.checkpoint();
            Path log=root.resolve("pages.cv4log"),idx=root.resolve("pages.cv4idx");
            byte[] oldIndex=Files.readAllBytes(idx);
            for(int i=1;i<=100;i++){
                a=page(A,i,60+i);
                store.writeBatch(List.of(a));
            }
            b=new Page(B,2,Map.of());store.writeBatch(List.of(b));
            long size=Files.size(log);
            check(!store.compact(size,1024*1024).compacted(),"minimum reclaim threshold");
            check(!store.compact(1,1).compacted(),"live copy cap");
            var result=store.compact(1,1024*1024);
            check(result.compacted()&&result.beforeBytes()==size&&result.afterBytes()==Files.size(log)&&result.afterBytes()<size/10,"history reclaimed");
            verify(store,a,b);
            System.out.println("Compaction fixture bytes: "+result.beforeBytes()+" -> "+result.afterBytes());
            var reopened=new RegionPageStore(root,4);
            check(reopened.startupScanBytes()==0,"replacement checkpoint");
            verify(reopened,a,b);
            // Simulate interrupted publication after the new log was moved but old index remained.
            Files.write(idx,oldIndex);
            reopened=new RegionPageStore(root,4);
            check(reopened.startupScanBytes()>0,"reject pre-compaction index");
            verify(reopened,a,b);
            try{reopened.writeBatch(List.of(page(B,2,1)));throw new AssertionError("stale tombstone revision");}
            catch(IllegalArgumentException expected){}
            reopened.checkpoint();byte[] compactIndex=Files.readAllBytes(idx);
            for(int i=101;i<=200;i++){a=page(A,i,60+i);reopened.writeBatch(List.of(a));}
            check(reopened.compact(1,1024*1024).compacted(),"repeat compaction");
            Files.write(idx,compactIndex);
            reopened=new RegionPageStore(root,4);
            check(reopened.startupScanBytes()>0,"reject older compacted generation");
            verify(reopened,a,b);
            a=page(A,201,261);reopened.writeBatch(List.of(a));reopened.checkpoint();
            long valid=Files.size(log);
            try(var out=new DataOutputStream(Files.newOutputStream(log,StandardOpenOption.APPEND))){
                out.writeInt(0x4356344c);out.writeInt(4096);out.write(new byte[10]);
            }
            reopened=new RegionPageStore(root,4);
            check(Files.size(log)==valid,"torn tail after compaction");
            verify(reopened,a,b);
            // Verification failure must leave the original log/index untouched.
            for(int i=202;i<=260;i++){a=page(A,i,60+i);reopened.writeBatch(List.of(a));}
            var raw=new PageTransactionLog(root);
            byte[] original=Files.readAllBytes(log);
            try{raw.compact(1,1024*1024,(key,rev,data)->{throw new IOException("verification failure");});
                throw new AssertionError("failed validation accepted");}
            catch(IOException expected){}
            check(Arrays.equals(original,Files.readAllBytes(log)),"failed verification preserves authoritative log");
            verify(new RegionPageStore(root,4),a,b);
            try(var list=Files.list(root)){check(list.noneMatch(p->p.getFileName().toString().startsWith(".compact-")),"no temp leak");}
            // Incremental compaction: read between slices, cancel on writes, recover an
            // interrupted private stage, and publish only after all latest pages verify.
            var sliced=new RegionPageStore(root,4);
            var c=new Page(C,1,Map.of());sliced.writeBatch(List.of(c));
            long slicedBefore=Files.size(log);
            Path stage=root.resolve(".compact-sliced.tmp");
            check(!sliced.compactSlice(1,1024*1024,1,1).compacted()&&Files.exists(stage),"first bounded slice");
            check(Files.size(log)==slicedBefore,"original log authoritative between slices");
            verify(sliced,a,b);
            a=page(A,261,321);sliced.writeBatch(List.of(a));
            check(!Files.exists(stage),"append cancels stage");verify(sliced,a,b);
            check(!sliced.compactSlice(1,1024*1024,1,1).compacted(),"restart slice");
            sliced=new RegionPageStore(root,4);
            check(!Files.exists(stage),"interrupted stage removed on reopen");verify(sliced,a,b);
            check(!sliced.compactSlice(1,1024*1024,1,1).compacted(),"slice 1");
            check(!sliced.compactSlice(1,1024*1024,1,1).compacted(),"slice 2");
            verify(sliced,a,b);
            var finalSlice=sliced.compactSlice(1,1024*1024,1,1);
            check(finalSlice.compacted()&&finalSlice.afterBytes()<finalSlice.beforeBytes()/10&&!Files.exists(stage),"final atomic publication");
            verify(sliced,a,b);check(sliced.revision(C)==1,"empty tombstone retained");
            sliced=new RegionPageStore(root,4);verify(sliced,a,b);
            check(sliced.revision(C)==1&&sliced.startupScanBytes()==0,"sliced checkpoint and tombstone reopen");
            for(int i=262;i<=300;i++){a=page(A,i,60+i);sliced.writeBatch(List.of(a));}
            var slicedRaw=new PageTransactionLog(root);byte[] beforeFailure=Files.readAllBytes(log);
            slicedRaw.compactSlice(1,1024*1024,1,1,(k,r,d)->{});
            try{slicedRaw.compactSlice(1,1024*1024,1,1,(k,r,d)->{throw new IOException("slice verification");});throw new AssertionError("failed slice published");}
            catch(IOException expected){}
            check(!Files.exists(stage)&&Arrays.equals(beforeFailure,Files.readAllBytes(log)),"failed later slice preserves original");
            verify(new RegionPageStore(root,4),a,b);
            // Large raw-frame fixture: exceed the former 8 MiB total-live cap, while
            // exercising the same transaction log, checksum, pointer and slice logic.
            // These opaque synthetic payloads are not actual Minecraft page encodings.
            Path large=Files.createDirectory(root.resolve("large"));
            var largeLog=new PageTransactionLog(large);
            byte[] payload=new byte[1024*1024];
            var random=new Random(81);random.nextBytes(payload);
            for(int rev=1;rev<=3;rev++){
                List<PageTransactionLog.Encoded> frames=new ArrayList<>();
                for(int i=0;i<12;i++)frames.add(new PageTransactionLog.Encoded(new Key(0,i,0),rev,payload));
                largeLog.appendEncoded(frames);
            }
            long largeBefore=Files.size(large.resolve("pages.cv4log"));
            check(!largeLog.compact(8L*1024*1024,8L*1024*1024,(k,r,d)->{}).compacted(),"former total-live cap skips large log");
            int[] verified={0};
            for(int i=0;i<12;i++){
                var largeResult=largeLog.compactSlice(8L*1024*1024,256L*1024*1024,1024*1024,32,(k,r,d)->{
                    check(r==3&&Arrays.equals(d,payload),"large latest frame intact");verified[0]++;
                });
                check(verified[0]==i+1,"one large page per slice");
                check(largeResult.compacted()==(i==11),"publication only on final slice");
                if(i<11)check(Files.size(large.resolve("pages.cv4log"))==largeBefore,"original large log still authoritative");
                else System.out.println("Large raw-frame compaction: "+largeResult.before()+" -> "+largeResult.after()+" bytes, 12 slices");
            }
            largeLog=new PageTransactionLog(large);
            for(int i=0;i<12;i++){var key=new Key(0,i,0);check(largeLog.revision(key)==3&&Arrays.equals(largeLog.read(key),payload),"large reopen exact");}
            System.out.println("PASS: compaction history reclaim, unchanged revisions/tombstones, repeat generation isolation, old checkpoint recovery, torn append, validation failure, bounded sliced work and interrupted stage recovery");
        }finally{ScaleTest.delete(root);}
    }
}
