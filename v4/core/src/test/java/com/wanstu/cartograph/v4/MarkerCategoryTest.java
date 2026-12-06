package com.wanstu.cartograph.v4;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static com.wanstu.cartograph.v4.MarkerStore.*;
public final class MarkerCategoryTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static Change change(Action a,Marker m){return new Change(a,m.id(),a==Action.UPSERT?m:null);}
    static int version(Path p)throws IOException{return ByteBuffer.wrap(Files.readAllBytes(p)).getInt(4);}
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("cv42-marker-categories");
        try{
            var p=root.resolve("markers.cv4");var s=new MarkerStore(p);
            var legacy=new Marker(new UUID(0,1),-200,75,300,"旧港口","保留描述",Icon.PORT,0xffcc55);
            var a=s.apply(0,change(Action.UPSERT,legacy));
            check(version(p)==1,"uncategorized write remains V1");
            byte[] original=Files.readAllBytes(p);
            check(new MarkerStore(p).read().active().equals(List.of(legacy))&&Arrays.equals(original,Files.readAllBytes(p)),"V1 read unchanged");
            var categorized=new Marker(legacy.id(),legacy.x(),legacy.y(),legacy.z(),legacy.name(),legacy.description(),legacy.icon(),legacy.color(),Category.TRANSPORT);
            a=s.apply(a.revision(),change(Action.UPSERT,categorized));
            check(version(p)==2&&new MarkerStore(p).read().active().equals(List.of(categorized)),"V2 category persisted");
            a=s.apply(a.revision(),change(Action.DELETE,categorized));
            check(new MarkerStore(p).read().trash().equals(List.of(categorized)),"trash preserves category");
            a=s.apply(a.revision(),change(Action.RESTORE,categorized));
            check(a.active().equals(List.of(categorized)),"restore preserves category");
            var other=new Marker(new UUID(0,2),4,80,5,"矿山","",Icon.PORT,0xffcc55,Category.RESOURCE);
            a=s.apply(a.revision(),change(Action.UPSERT,other));
            var layers=new MapLayers();
            check(layers.markerVisible(categorized)&&layers.markerVisible(other),"default all");
            layers.setAllMarkerCategories(false);
            layers.toggleMarkerCategory(Category.TRANSPORT);
            check(layers.markerVisible(categorized)&&!layers.markerVisible(other)&&layers.structuresActive(),"filter independent of identical icon and structure layer");
            layers.toggle(MapLayers.Layer.MARKERS);
            check(!layers.markerVisible(categorized)&&layers.markerCategoryVisible(Category.TRANSPORT),"master preserves mask");
            layers.toggle(MapLayers.Layer.MARKERS);
            var pref=root.resolve("preferences.dat");
            var display=new MapDisplaySettings();
            MapPreferences.defaults().write(pref);
            check(version(pref)==1&&MapPreferences.read(pref).markerCategories()==ALL_CATEGORIES,"V1 preferences default all");
            var saved=MapPreferences.capture(MapRaster.Style.SATELLITE_MODERN,layers,display);
            saved.write(pref);check(version(pref)==3&&MapPreferences.read(pref).equals(saved),"V3 all-hidden custom default persists");
            check(!MapPreferences.read(pref).customMarkerCategoriesDefaultVisible(),"custom categories stay hidden after restart");
            var legacyLayers=new MapLayers();
            for(var category:Category.values())if(category!=Category.TRANSPORT)legacyLayers.toggleMarkerCategory(category);
            var legacyPrefs=MapPreferences.capture(MapRaster.Style.SATELLITE_MODERN,legacyLayers,display);
            legacyPrefs.write(pref);check(version(pref)==2&&MapPreferences.read(pref).equals(legacyPrefs),"V2 builtin-only filter persistence");
            check(MapPreferences.read(pref).customMarkerCategoriesDefaultVisible(),"V2 default custom visible");
            saved.write(pref);
            var restored=new MapLayers();MapPreferences.read(pref).apply(restored,new MapDisplaySettings());
            check(restored.markerVisible(categorized)&&!restored.markerVisible(other),"restart filter");
            byte[] bad=Files.readAllBytes(p);bad[bad.length-1]^=1;Files.write(p,bad);
            try{s.read();throw new AssertionError("corrupt marker accepted");}catch(IOException expected){}
            check(Arrays.equals(bad,Files.readAllBytes(p)),"corrupt file unchanged");
            System.out.println("PASS: legacy markers, V2 categories, independent icon/filter, delete/restore/restart, legacy preferences, V2 masks, V3 custom visibility, corruption rejection");
        }finally{try(var walk=Files.walk(root)){for(var f:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
    }
}
