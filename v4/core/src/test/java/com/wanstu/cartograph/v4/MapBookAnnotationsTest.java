package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapBookAnnotationsTest{
    static void check(boolean v,String message){if(!v)throw new AssertionError(message);}
    static MarkerStore.Marker marker(int x,int z,MarkerStore.Category c){return new MarkerStore.Marker(UUID.randomUUID(),x,64,z,"标点","",MarkerStore.Icon.FLAG,0xffcc55,c);}
    public static void main(String[] args){
        var b=MapBookPageLayout.bounds(-2,3,0);
        var inside=marker(-256,384,MarkerStore.Category.GENERAL);
        var last=marker(-129,511,MarkerStore.Category.TRANSPORT);
        var outside=marker(-128,384,MarkerStore.Category.GENERAL);
        var deleted=marker(-200,410,MarkerStore.Category.GENERAL);
        var markers=new MarkerStore.Snapshot(1,List.of(inside,last,outside),List.of(deleted));
        var region=NamedRegion.between(UUID.randomUUID(),-260,390,-140,470,"区","",0xffaa55);
        var outsideRegion=NamedRegion.between(UUID.randomUUID(),-120,400,-90,430,"外","",0xffaa55);
        var poly=NamedRegion.polygon(UUID.randomUUID(),List.of(new RegionPolygon.Point(-220,400),new RegionPolygon.Point(-100,410),new RegionPolygon.Point(-220,440)),"多边形","",0xffaa55);
        var regions=new NamedRegionStore.Snapshot(1,List.of(region,outsideRegion,poly),List.of());
        var layers=new MapLayers();
        var p=MapBookAnnotations.plan(b,markers,regions,layers);
        check(p.markers().equals(List.of(inside,last)),"exclusive page and trash");
        check(p.names().contains(region)&&!p.names().contains(outsideRegion)&&p.edges().isEmpty(),"name defaults");
        layers.toggle(MapLayers.Layer.REGION_BORDERS);p=MapBookAnnotations.plan(b,markers,regions,layers);
        check(p.edges().size()>=5,"clipped rectangle/polygon edges");
        for(var e:p.edges()){
            var s=e.line();for(double v:new double[]{s.x0(),s.x1(),s.y0(),s.y1()})check(v>=-1e-7&&v<=128+1e-7,"page-local edge");
        }
        layers.toggleMarkerCategory(MarkerStore.Category.TRANSPORT);
        check(MapBookAnnotations.plan(b,markers,regions,layers).markers().equals(List.of(inside)),"category filter");
        layers.toggle(MapLayers.Layer.REGIONS);
        check(MapBookAnnotations.plan(b,markers,regions,layers).names().isEmpty(),"independent border visibility");
        layers.toggle(MapLayers.Layer.MARKERS);
        check(MapBookAnnotations.plan(b,markers,regions,layers).markers().isEmpty(),"marker layer disabled");
        check(markers.active().size()==3&&markers.trash().size()==1&&regions.active().size()==3,"source snapshots unchanged");
        System.out.println("PASS: page edges, marker bounds, trash, categories, independent layers, immutable sources");
    }
}
