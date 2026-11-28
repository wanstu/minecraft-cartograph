package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.StructureIndex.*;

public final class StructureIndexBatchTest{
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
    static ChunkStarts c(int x,int z,String type){
        return new ChunkStarts(x,z,type==null?List.of():List.of(new Start(type,x,z)));
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-structure-batch-");
        try{
            var batched=new StructureIndex(root.resolve("batched"));
            var sequential=new StructureIndex(root.resolve("sequential"));
            List<ChunkStarts> initial=List.of(c(-1,0,"test:a"),c(0,0,"test:b"),c(1,0,"test:c"),c(32,0,"test:d"));
            check(batched.replaceBatch(initial)==3,"three initial owner-region writes");
            for(var item:initial)sequential.replace(item.x(),item.z(),item.starts());
            check(sequential.writeCount()==4&&batched.writeCount()==3,"batch reduces four file writes to two");
            List<ChunkStarts> updates=List.of(c(-1,0,"test:changed"),c(0,0,null),c(1,0,"test:added"),c(32,0,"test:changed"));
            long before=batched.writeCount();
            check(batched.replaceBatch(updates)==3&&batched.writeCount()-before==3,"one write per changed region");
            for(var item:updates)sequential.replace(item.x(),item.z(),item.starts());
            for(int x=-1;x<=1;x++){
                var expected=sequential.query(new Bounds(x,0,x,0)).starts();
                var actual=batched.query(new Bounds(x,0,x,0)).starts();
                check(actual.equals(expected),"exact result "+x);
            }
            check(new StructureIndex(root.resolve("batched")).query(new Bounds(-16,0,511,15)).starts()
                .equals(new StructureIndex(root.resolve("sequential")).query(new Bounds(-16,0,511,15)).starts()),"durable restart parity");
            before=batched.writeCount();
            check(batched.replaceBatch(updates)==0&&batched.writeCount()==before,"idempotent batch no IO");
            try{batched.replaceBatch(List.of(c(3,3,"test:valid"),new ChunkStarts(4,4,List.of(new Start("test:wrong",3,4)))));throw new AssertionError("wrong owner accepted");}
            catch(IllegalArgumentException expected){}
            check(batched.writeCount()==before,"invalid batch prevalidated before writes");
            var manyBatched=new StructureIndex(root.resolve("many-batched"));
            var manySequential=new StructureIndex(root.resolve("many-sequential"));
            List<ChunkStarts> many=new ArrayList<>();
            for(int z=0;z<2;z++)for(int x=0;x<32;x++)many.add(c(x,z,"test:bulk"));
            check(manyBatched.replaceBatch(many)==1&&manyBatched.writeCount()==1,"64 chunks coalesced to one owner-region write");
            for(var item:many)manySequential.replace(item.x(),item.z(),item.starts());
            check(manySequential.writeCount()==64,"sequential reference writes once per chunk");
            check(manyBatched.query(new Bounds(0,0,31,1)).starts().size()==64,"64 exact starts");
            System.out.println("PASS: multi-chunk region batching, 64-to-1 atomic writes, negative coordinates, exact removal/replacement, restart, idempotence and prevalidation");
        }finally{ScaleTest.delete(root);}
    }
}
