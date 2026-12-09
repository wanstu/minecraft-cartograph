package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

public final class ArchiveFocusBoundsTest {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("cv4-focus-bounds-");
        try{
            var region=Files.createDirectory(root.resolve("region"));
            ArchiveBurstTest.fixture(region.resolve("r.-1.0.mca"),48,-32,0);
            ArchiveBurstTest.fixture(region.resolve("r.1.0.mca"),48,32,0);
            var plan=MapViewport.plan(0,16,1,1000,400,384);
            var focus=ArchiveFocus.fromView(0,16,plan.keys());
            check(focus.contains(-32,0)&&focus.contains(47,0)==false,"near view bound matches actual page extent");
            for(var key:plan.keys()){
                int size=2<<key.lod();
                check(focus.contains(key.x()*size,key.z()*size)&&focus.contains((key.x()+1)*size-1,(key.z()+1)*size-1),"every planned page included");
            }
            try(var c=new ArchiveFocus.Cursor(focus,region)){
                var all=new HashSet<Position>();
                var first=c.next(1);
                check(first.equals(List.of(new Position(focus.x(),focus.z()))),"center first");
                all.addAll(first);
                while(!c.exhausted())for(var p:c.next(128))check(all.add(p),"unique near coordinate");
                check(all.size()==focus.area(),"all near-view coordinates exactly once");
            }
            var broad=new ArchiveFocus(32,0,-100000,-100000,100000,100000);
            try(var c=new ArchiveFocus.Cursor(broad,region)){
                var all=new HashSet<Position>();
                var first=c.next(1);
                check(first.equals(List.of(new Position(32,0))),"broad view anchor region first despite distant file creation order");
                all.addAll(first);
                for(int i=0;i<20&&!c.exhausted();i++)for(var p:c.next(128))check(all.add(p),"unique saved slot");
                check(c.exhausted()&&all.size()==96,"large view visits only existing saved slots, not millions of empty chunks");
                check(all.contains(new Position(-32,0))&&all.contains(new Position(47,1)),"far edges visited");
            }
            var io=new WorldIoService(root.resolve("geo"),2,32);
            try{
                var rectangle=new ArchiveFocus(0,0,-32,0,63,1);
                boolean done=false;
                for(int i=0;i<100&&!done;i++)
                    done=io.focusArchiveStep("minecraft:overworld",region,-16,16,LiveShardBootstrapTest.MAPPER,rectangle).get(10,TimeUnit.SECONDS);
                check(done,"focus scan exhausted");
                for(int x:new int[]{-32,-1,32,63}){
                    var page=io.read("minecraft:overworld",new Key(0,Math.floorDiv(x,2),0)).get(5,TimeUnit.SECONDS);
                    check(!page.data().entries().isEmpty(),"true source visible at edge "+x);
                }
                check(LiveShardBootstrapTest.drain(io,region).committed()==96,"global coverage not limited or double counted");
            }finally{check(io.close(15,TimeUnit.SECONDS),"close");}
            System.out.println("PASS: actual page bounds; exact center-first near scan; sparse large viewport only existing slots; edge publication; global coverage");
        }finally{ScaleTest.delete(root);}
    }
}
