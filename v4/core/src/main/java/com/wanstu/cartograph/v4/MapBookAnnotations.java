package com.wanstu.cartograph.v4;

import java.util.*;

/** Read-only page-local view of the world's existing annotations.
 * Coordinates are relative to the selected page, never to a neighboring page.
 * No annotation is copied into the item or changed by reading it. */
public final class MapBookAnnotations {
    private MapBookAnnotations(){}
    public static final int MAX_MARKERS=128,MAX_REGIONS=64;
    public record Edge(RegionLineClip.Segment line,int color){}
    public record Plan(List<MarkerStore.Marker> markers,List<NamedRegion> names,List<Edge> edges){
        public Plan{markers=List.copyOf(markers);names=List.copyOf(names);edges=List.copyOf(edges);}
    }
    public static boolean contains(MapBookPageLayout.Bounds b,double x,double z){
        return x>=b.minX()&&x<b.maxX()+1.0&&z>=b.minZ()&&z<b.maxZ()+1.0;
    }
    public record Block(int x,int z){}
    public static Block blockAt(MapBookPageLayout.Bounds b,int left,int top,int side,double x,double y){
        if(side<=0||!Double.isFinite(x)||!Double.isFinite(y)||x<left||y<top||x>=left+side||y>=top+side)return null;
        return new Block((int)b.minX()+(int)Math.floor((x-left)*128/side),(int)b.minZ()+(int)Math.floor((y-top)*128/side));
    }
    public static Plan plan(MapBookPageLayout.Bounds b,MarkerStore.Snapshot markers,NamedRegionStore.Snapshot regions,MapLayers layers){
        List<MarkerStore.Marker> points=markers==null?List.of():markers.active().stream()
            .filter(m->layers.markerVisible(m)&&contains(b,m.x()+.5,m.z()+.5)).limit(MAX_MARKERS).toList();
        var names=new ArrayList<NamedRegion>();var edges=new ArrayList<Edge>();
        if(regions!=null&&(layers.visible(MapLayers.Layer.REGIONS)||layers.visible(MapLayers.Layer.REGION_BORDERS))){
            var bounds=new MapProjection.Bounds(b.minX(),b.minZ(),b.maxX()+1.,b.maxZ()+1.);
            var visible=regions.active().stream().filter(r->r.intersects(bounds))
                .sorted(Comparator.comparingLong(NamedRegion::area).reversed().thenComparing(NamedRegion::id)).limit(MAX_REGIONS).toList();
            for(var r:visible){
                if(layers.visible(MapLayers.Layer.REGIONS)&&contains(b,r.centerX(),r.centerZ()))names.add(r);
                if(!layers.visible(MapLayers.Layer.REGION_BORDERS))continue;
                if(r.polygon()==null){
                    edge(edges,b,r.minX(),r.minZ(),r.maxX()+1.,r.minZ(),r.color());
                    edge(edges,b,r.maxX()+1.,r.minZ(),r.maxX()+1.,r.maxZ()+1.,r.color());
                    edge(edges,b,r.maxX()+1.,r.maxZ()+1.,r.minX(),r.maxZ()+1.,r.color());
                    edge(edges,b,r.minX(),r.maxZ()+1.,r.minX(),r.minZ(),r.color());
                }else{
                    var pts=r.polygon().points();
                    for(int i=0;i<pts.size();i++){
                        var a=pts.get(i);var c=pts.get((i+1)%pts.size());
                        edge(edges,b,a.x(),a.z(),c.x(),c.z(),r.color());
                    }
                }
            }
        }
        return new Plan(points,names,edges);
    }
    private static void edge(List<Edge> out,MapBookPageLayout.Bounds b,double x0,double z0,double x1,double z1,int color){
        var s=RegionLineClip.clip(x0-b.minX(),z0-b.minZ(),x1-b.minX(),z1-b.minZ(),128,128);
        if(s!=null&&Math.hypot(s.x1()-s.x0(),s.y1()-s.y0())>1e-8)out.add(new Edge(s,color));
    }
}
