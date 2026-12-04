package com.wanstu.cartograph.v4;
import java.nio.file.*;
import java.util.*;
import com.wanstu.cartograph.v4.MarkerStore.*;
public final class MarkerCategoryStoreTest {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("marker-categories"),file=dir.resolve("markers.cv4");
        try{
            MarkerStore store=new MarkerStore(file);long rev=0;
            var category=CustomCategory.create("港口",0x55b7d8);
            var snap=store.applyCategory(rev,CategoryChange.create(category));rev=snap.revision();
            check(snap.categories().equals(List.of(category)),"create persisted");
            var active=new Marker(UUID.randomUUID(),12,64,30,"码头","",Icon.PORT,0xffcc55,category.id());
            snap=store.apply(rev,new Change(Action.UPSERT,active.id(),active));rev=snap.revision();
            var deleted=new Marker(UUID.randomUUID(),14,64,32,"旧港","",Icon.FLAG,0xffcc55,category.id());
            snap=store.apply(rev,new Change(Action.UPSERT,deleted.id(),deleted));rev=snap.revision();
            snap=store.apply(rev,new Change(Action.DELETE,deleted.id(),null));rev=snap.revision();
            var renamed=new CustomCategory(category.id(),"贸易港",0x55b7d8);
            snap=store.applyCategory(rev,CategoryChange.rename(renamed));rev=snap.revision();
            check(snap.categories().get(0).name().equals("贸易港"),"rename preserves id");
            check(snap.active().get(0).customCategoryId().equals(category.id()),"active still linked");
            check(snap.trash().get(0).customCategoryId().equals(category.id()),"trash still linked");
            try{store.applyCategory(rev,CategoryChange.create(CustomCategory.create("贸易港",1)));throw new AssertionError("duplicate name accepted");}
            catch(IllegalStateException expected){}
            try{store.applyCategory(rev,CategoryChange.delete(category.id(),category.id()));throw new AssertionError("self migration accepted");}
            catch(IllegalStateException expected){}
            var target=CustomCategory.create("中转分类",0x76c78a);
            snap=store.applyCategory(rev,CategoryChange.create(target));rev=snap.revision();
            snap=store.applyCategory(rev,CategoryChange.delete(category.id(),target.id()));rev=snap.revision();
            check(snap.categories().equals(List.of(target)),"category deleted into selected custom target");
            check(snap.active().get(0).customCategoryId().equals(target.id()),"active migrated to custom target");
            check(snap.trash().get(0).customCategoryId().equals(target.id()),"trash migrated to custom target");
            snap=store.applyCategory(rev,CategoryChange.delete(target.id(),MarkerStore.builtinId(Category.GENERAL)));rev=snap.revision();
            check(snap.categories().isEmpty(),"last custom category deleted");
            check(snap.active().get(0).category()==Category.GENERAL&&!snap.active().get(0).customCategory(),"active migrated to builtin");
            check(snap.trash().get(0).category()==Category.GENERAL&&!snap.trash().get(0).customCategory(),"trash migrated to builtin");
            var disk=new MarkerStore(file).read();check(disk.equals(snap),"atomic round trip");
            var layers=new MapLayers();var customMarker=new Marker(UUID.randomUUID(),1,64,2,"过滤测试","",Icon.POINT,0xabcdef,category.id());
            check(layers.markerVisible(customMarker),"new custom category visible by default");
            layers.toggleMarkerCategory(category.id());check(!layers.markerVisible(customMarker),"custom category can be hidden");
            layers.setAllMarkerCategories(false);check(!layers.markerVisible(customMarker),"none hides future custom categories");
            layers.toggleMarkerCategory(category.id());check(layers.markerVisible(customMarker),"custom category can be restored after none");
            layers.setAllMarkerCategories(true);check(layers.markerVisible(customMarker),"all shows custom categories");
            try{store.applyCategory(rev,CategoryChange.delete(category.id(),MarkerStore.builtinId(Category.GENERAL)));throw new AssertionError("deleted category removed twice");}
            catch(IllegalStateException expected){}
            try{store.applyCategory(rev-1,CategoryChange.create(CustomCategory.create("Stale",1)));throw new AssertionError("stale revision accepted");}
            catch(IllegalStateException expected){}
            check(new MarkerStore(file).read().equals(snap),"failed changes do not mutate file");
            System.out.println("PASS: category create/rename/delete, active+trash migration, duplicate/self/stale rejection and persistence");
        }finally{
            try(var paths=Files.walk(dir)){paths.sorted(Comparator.reverseOrder()).forEach(p->{try{Files.deleteIfExists(p);}catch(Exception ignored){}});}
        }
    }
}
