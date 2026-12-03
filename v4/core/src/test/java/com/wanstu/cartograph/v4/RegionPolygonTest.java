package com.wanstu.cartograph.v4;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.MarkerStore.Action;
import static com.wanstu.cartograph.v4.RegionPolygon.Point;
public final class RegionPolygonTest {
    static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    static List<Point> points(int... xy){var p=new ArrayList<Point>();for(int i=0;i<xy.length;i+=2)p.add(new Point(xy[i],xy[i+1]));return p;}
    static void invalid(int... xy){try{new RegionPolygon(points(xy));throw new AssertionError("accepted invalid polygon");}catch(IllegalArgumentException expected){}}
    static NamedRegionStore.Change change(Action a,NamedRegion r){return new NamedRegionStore.Change(a,r.id(),a==Action.UPSERT?r:null);}
    static int version(Path p)throws Exception{return ByteBuffer.wrap(Files.readAllBytes(p)).getInt(4);}
    public static void main(String[] args)throws Exception{
        var vertices=points(-10,-10,10,-10,10,-5,-5,-5,-5,10,-10,10);
        var polygon=NamedRegion.polygon(new UUID(0,2),vertices,"山谷","不规则边界",0x72b9e8);
        check(polygon.area()==175,"concave area");
        check(polygon.contains(-7,8)&&!polygon.contains(0,0)&&polygon.contains(10,-7),"concave containment and edge");
        check(polygon.contains(polygon.centerX(),polygon.centerZ()),"label inside polygon");
        vertices.clear();check(polygon.polygon().points().size()==6,"immutable defensive copy");
        var reverse=new ArrayList<>(polygon.polygon().points());Collections.reverse(reverse);
        var reversed=new RegionPolygon(reverse);check(reversed.area()==175&&reversed.contains(-7,8),"orientation independent");
        invalid(0,0,3,3,0,3,3,0);
        invalid(0,0,3,0,1,0,3,3,0,3);
        invalid(0,0,1,1,2,2);
        invalid(0,0,3,0,3,3,0,0);
        invalid(0,0,6,0,6,6,3,0,0,6);
        var extreme=new RegionPolygon(points(-30000000,-30000000,30000000,-30000000,30000000,30000000,-30000000,30000000));
        check(extreme.area()==3600000000000000L&&extreme.contains(0,0),"world-limit area");
        var rectangle=NamedRegion.between(new UUID(0,1),-10,-10,9,9,"旧矩形","",0xffffff);
        check(NamedRegion.select(List.of(rectangle,polygon),-7,8).equals(polygon)&&NamedRegion.select(List.of(rectangle,polygon),0,0).equals(rectangle),"selection by true area");
        var root=Files.createTempDirectory("cv42-polygon");
        try{
            var p=root.resolve("regions.cv4");var store=new NamedRegionStore(p);
            var snap=store.apply(0,change(Action.UPSERT,rectangle));check(version(p)==1,"legacy rectangle preserved");
            byte[] old=Files.readAllBytes(p);check(store.read().equals(snap)&&Arrays.equals(old,Files.readAllBytes(p)),"read no rewrite");
            snap=store.apply(snap.revision(),change(Action.UPSERT,polygon));
            check(version(p)==2&&store.read().equals(snap),"mixed rectangle/polygon round trip");
            var edited=NamedRegion.polygon(polygon.id(),points(-3,-3,3,-3,0,3),"新名称","新边界",0xffcc55);
            snap=store.apply(snap.revision(),change(Action.UPSERT,edited));
            check(store.read().active().contains(edited)&&edited.area()==18,"boundary/name/color edit same UUID");
            snap=store.apply(snap.revision(),change(Action.DELETE,edited));
            check(store.read().trash().equals(List.of(edited)),"trash geometry");
            snap=store.apply(snap.revision(),change(Action.RESTORE,edited));
            check(store.read().active().contains(edited),"restore geometry");
            byte[] bad=Files.readAllBytes(p);bad[bad.length-1]^=1;Files.write(p,bad);
            try{store.read();throw new AssertionError("checksum accepted");}catch(java.io.IOException expected){}
            check(Arrays.equals(bad,Files.readAllBytes(p)),"corrupt unchanged");
            System.out.println("PASS: concave polygon, interior label, true overlap, invalid outlines, world-limit arithmetic, V1/V2 storage, re-boundary edit, restore, corruption");
        }finally{try(var files=Files.walk(root)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
    }
}
