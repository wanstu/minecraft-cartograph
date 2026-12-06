package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.RegionPolygon.Point;
public final class RegionSurfaceFillTest{
    private static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static double area(RegionSurfaceFill.Result result){
        double total=0;
        for(var t:result.triangles()){
            var a=t.a();var b=t.b();var c=t.c();
            total+=Math.abs((b.x()-a.x())*(c.z()-a.z())-(b.z()-a.z())*(c.x()-a.x()))*.5;
        }
        return total;
    }
    public static void main(String[] args){
        var rect=NamedRegion.between(UUID.randomUUID(),-4,-4,3,3,"rect","",0xaabbcc);
        var bounds=new MapProjection.Bounds(-10,-10,10,10);
        var full=RegionSurfaceFill.plan(List.of(rect),bounds,0,1000,(x,z)->new SurfaceAnchor.Sample(x+z,0));
        check(Math.abs(area(full)-64)<1e-8&&!full.limited(),"full rectangle");
        for(var t:full.triangles()){
            double x=(t.a().x()+t.b().x()+t.c().x())/3,z=(t.a().z()+t.b().z()+t.c().z())/3;
            check(t.y()==Math.floor(x)+Math.floor(z)&&t.color()==rect.color(),"cell exact heights and color");
        }
        var missing=RegionSurfaceFill.plan(List.of(rect),bounds,0,1000,(x,z)->x<0?null:new SurfaceAnchor.Sample(64,0));
        check(Math.abs(area(missing)-32)<1e-8,"unknown cells remain holes");
        var finer=RegionSurfaceFill.plan(List.of(rect),bounds,1,1000,(x,z)->new SurfaceAnchor.Sample(64,0));
        check(finer.triangles().isEmpty(),"no unverified fine patch interpolation");
        var coarse=RegionSurfaceFill.plan(List.of(rect),bounds,1,1000,(x,z)->new SurfaceAnchor.Sample(64,2));
        check(Math.abs(area(coarse)-64)<1e-8,"coarse observed fallback");
        var concave=NamedRegion.polygon(UUID.randomUUID(),List.of(new Point(-4,-4),new Point(4,-4),new Point(4,0),new Point(0,0),new Point(0,4),new Point(-4,4)),"L","",0x123456);
        for(int lod=0;lod<=3;lod++){
            int level=lod;
            var result=RegionSurfaceFill.plan(List.of(concave),bounds,lod,1000,(x,z)->new SurfaceAnchor.Sample(70,level));
            check(Math.abs(area(result)-48)<1e-8,"concave area lod "+lod);
            for(var t:result.triangles())check(concave.contains((t.a().x()+t.b().x()+t.c().x())/3,(t.a().z()+t.b().z()+t.c().z())/3),"concave centroid");
        }
        var clipped=RegionSurfaceFill.plan(List.of(rect),new MapProjection.Bounds(-1.5,-2.5,2.5,1.5),0,1000,(x,z)->new SurfaceAnchor.Sample(64,0));
        check(Math.abs(area(clipped)-16)<1e-8,"fractional view clipping");
        var large=NamedRegion.between(UUID.randomUUID(),-30000000,-30000000,30000000,30000000,"huge","",0xffffff);
        var tiny=NamedRegion.between(UUID.randomUUID(),0,0,0,0,"tiny","",0xabcdef);
        var bounded=RegionSurfaceFill.plan(List.of(large,tiny),new MapProjection.Bounds(-30000000,-30000000,30000001,30000001),0,8,(x,z)->new SurfaceAnchor.Sample(64,0));
        check(bounded.limited()&&bounded.visited()<=8&&Math.abs(area(bounded)-1)<1e-8,"oversized fill omitted, later small region preserved");
        var partial=RegionSurfaceFill.plan(List.of(rect),bounds,0,65,(x,z)->new SurfaceAnchor.Sample(64,0));
        check(partial.limited()&&partial.triangles().isEmpty()&&partial.visited()<=65,"no partial budget prefix");
        System.out.println("PASS: terrain cell height, holes, LOD, exact concave area, view clipping and bounded all-or-nothing fallback");
    }
}
