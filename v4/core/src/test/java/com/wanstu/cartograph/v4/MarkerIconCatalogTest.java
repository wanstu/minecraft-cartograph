package com.wanstu.cartograph.v4;
import java.nio.file.*;
import java.util.*;
import com.wanstu.cartograph.v4.MarkerStore.*;
public final class MarkerIconCatalogTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        var legacy=List.of(Icon.POINT,Icon.HOME,Icon.FLAG,Icon.MINE,Icon.PORT,Icon.FARM);
        for(int i=0;i<legacy.size();i++)check(legacy.get(i).ordinal()==i,"legacy ID");
        var all=MarkerIconCatalog.find(null,"",Icon::name,Enum::name);
        check(all.size()==41&&EnumSet.copyOf(all).size()==41,"41 unique picker icons");
        check(EnumSet.copyOf(all).equals(EnumSet.allOf(Icon.class)),"complete catalog");
        check(MarkerIconCatalog.find(null,"港口",i->i==Icon.PORT?"港口":i.name(),Enum::name).equals(List.of(Icon.PORT)),"localized query");
        check(MarkerIconCatalog.find(null,"  TREASURE ",Icon::name,Enum::name).equals(List.of(Icon.TREASURE)),"normalized query");
        check(MarkerIconCatalog.find(MarkerIconCatalog.Group.TRANSPORT,"",Icon::name,Enum::name).size()==6,"group filter");
        check(MarkerIconCatalog.find(MarkerIconCatalog.Group.TRANSPORT,"TREASURE",Icon::name,Enum::name).isEmpty(),"group/search intersection");
        check(MarkerIconCatalog.find(null,"not-a-real-icon",Icon::name,Enum::name).isEmpty(),"empty query result");
        Set<MapIcons.Icon> shapes=EnumSet.noneOf(MapIcons.Icon.class);
        for(var icon:all)check(shapes.add(MapIcons.marker(icon)),"unique marker graphic");
        Path dir=Files.createTempDirectory("cartograph-icons");
        Path file=dir.resolve("markers.bin");
        try{
            var store=new MarkerStore(file);long rev=0;int n=0;
            for(var icon:all){
                var marker=new Marker(UUID.randomUUID(),n++,64,0,icon.name(),"",icon,0xffcc55,Category.GENERAL);
                rev=store.apply(rev,new Change(Action.UPSERT,marker.id(),marker)).revision();
            }
            var snapshot=new MarkerStore(file).read();
            check(snapshot.active().stream().map(Marker::icon).toList().equals(all),"persistent icon roundtrip");
            check(snapshot.revision()==41,"revision");
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        System.out.println("PASS: all 41 unique picker icons, six legacy IDs, group/search and persistence roundtrip");
    }
}
