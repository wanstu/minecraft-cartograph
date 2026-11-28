package com.wanstu.cartograph.v4;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.StructureIndex.*;
public final class StructureIndexTest{
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("cv4-structures");
        try{
            var s=new StructureIndex(root);var a=new Start("minecraft:village_plains",-1,0);var b=new Start("mod:port",0,0);
            var view=new Bounds(-2,-2,2,2);
            check(!s.replace(4,4,List.of())&&Files.list(root).count()==0,"empty no write");
            check(s.replace(-1,0,List.of(a,a))&&s.replace(0,0,List.of(b)),"cross-region");
            check(!s.replace(-1,0,List.of(a)),"dedup no-op");
            var footprint=new Footprint();footprint.add(-20,1,-10,9);footprint.add(520,3,550,13);
            var shifted=footprint.finish(a.type(),-1,0);
            check(shifted.exactCenter()&&shifted.x()==265&&shifted.z()==7,"observed union center");
            check(!s.matches(-1,0,List.of(shifted)),"position changes are not identity equality");
            check(s.replace(-1,0,List.of(shifted))&&s.matches(-1,0,List.of(shifted)),"position revision");
            check(new StructureIndex(root).query(new Bounds(16,0,16,0)).starts().equals(List.of(shifted)),"displaced center across chunk");
            var cross=new Start("mod:port",31,0,520,8,true);
            check(s.replace(31,0,List.of(cross))&&new StructureIndex(root).query(new Bounds(32,0,32,0)).starts().equals(List.of(cross)),"owner region halo");
            check(s.replace(31,0,List.of())&&s.replace(-1,0,List.of(a)),"restore fixture");
            var negative=new Footprint();negative.add(-20,-21,-19,-20);
            check(negative.finish(a.type(),-1,-1).x()==-20&&negative.finish(a.type(),-1,-1).z()==-21,"negative floor center");
            var far=new Footprint();far.add(900,0,1000,10);
            check(!far.finish(a.type(),-1,0).exactCenter(),"far center fallback");
            negative.invalidate();check(!negative.finish(a.type(),-1,-1).exactCenter(),"partial invalid fallback");
            check(new StructureIndex(root).query(view).starts().equals(List.of(a,b)),"restart and negative boundary");
            check(s.replace(-1,0,List.of())&&s.query(view).starts().equals(List.of(b)),"authoritative removal");
            check(s.query(new Bounds(-10000,-10000,10000,10000)).limited(),"bounded wide query");
            // Same-region sorted range splice, empty and unchanged queries across all
            // 1024 chunk positions, with exact center updates and removals.
            var dense=new StructureIndex(root.resolve("dense"));
            var expected=new ArrayList<Start>();
            for(int x=0;x<32;x++)for(int z=0;z<32;z+=4){
                var start=new Start("mod:port",x,z);dense.replace(x,z,List.of(start));expected.add(start);
            }
            long revision=dense.revision();
            for(int repeat=0;repeat<10;repeat++)for(int x=0;x<32;x++)for(int z=0;z<32;z++){
                var facts=z%4==0?List.of(new Start("mod:port",x,z)):List.<Start>of();
                check(dense.matches(x,z,facts)&&!dense.replace(x,z,facts),"dense no-op range");
            }
            check(dense.revision()==revision,"10240 recaptures do not change epoch");
            var extra=new Start("mod:extra",12,12);var original=new Start("mod:port",12,12);
            check(dense.replace(12,12,List.of(original,extra,extra)),"sorted duplicate splice");
            check(dense.matches(12,12,List.of(extra,original)),"canonical range match");
            check(dense.replace(12,12,List.of(original)),"restore exact sorted range");
            check(new StructureIndex(root.resolve("dense")).query(new Bounds(0,0,31,31)).starts().equals(expected),"dense reopen exact");
            var p=root.resolve("r.0.0.cv4s");byte[] corrupt=Files.readAllBytes(p);corrupt[corrupt.length-1]^=1;Files.write(p,corrupt);
            try{new StructureIndex(root).query(view);throw new AssertionError("corruption");}catch(java.io.IOException corruptIndex){}
            System.out.println("PASS: sparse start index, duplicate/no-op, negative boundary, reopen, removal, bounded query and CRC");
        }finally{ScaleTest.delete(root);}
    }
}
