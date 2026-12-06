package com.wanstu.cartograph.v4;
import java.util.*;

/** Bounded terrain-conforming fill of exact region footprints.
 * Clip each triangle to actual rendered grid cells. Never paint unknown terrain.
 * If a region cannot fit the remaining budget, omit that region's fill rather
 * than display an arbitrary incomplete prefix; its independent outline remains. */
public final class RegionSurfaceFill {
    private RegionSurfaceFill(){}
    public static final int MAX_VISITS=8192,MAX_TRIANGLES=32768;
    public record Point(double x,double z){}
    public record Triangle(Point a,Point b,Point c,float y,int color){}
    public record Result(List<Triangle> triangles,int visited,boolean limited){}
    private record Source(Point a,Point b,Point c){}
    public static Result plan(List<NamedRegion> regions,MapProjection.Bounds view,int lod,int budget,RegionDrape.Height height){
        if(lod<0||lod>10||budget<0||budget>MAX_VISITS)throw new IllegalArgumentException("Fill budget/LOD");
        var out=new ArrayList<Triangle>();int visited=0;boolean limited=false;
        int cell=1<<lod;
        if(view.maxX()<=view.minX()||view.maxZ()<=view.minZ())return new Result(List.of(),0,false);
        for(var region:regions){
            if(!region.intersects(view))continue;
            var local=new ArrayList<Triangle>();
            boolean complete=true;
            outer:for(var triangle:source(region)){
                var clipped=clipBox(List.of(triangle.a(),triangle.b(),triangle.c()),view.minX(),view.minZ(),view.maxX(),view.maxZ());
                if(clipped.size()<3)continue;
                double x0=clipped.stream().mapToDouble(Point::x).min().orElseThrow(),x1=clipped.stream().mapToDouble(Point::x).max().orElseThrow();
                double z0=clipped.stream().mapToDouble(Point::z).min().orElseThrow(),z1=clipped.stream().mapToDouble(Point::z).max().orElseThrow();
                long ix0=(long)Math.floor(x0/cell),ix1=(long)Math.ceil(x1/cell),iz0=(long)Math.floor(z0/cell),iz1=(long)Math.ceil(z1/cell);
                // Conservative upper bound; avoid scanning giant thin regions.
                long nx=ix1-ix0,nz=iz1-iz0;
                if(nx<=0||nz<=0)continue;
                if(nx>budget-visited||nz>(budget-visited)/nx){complete=false;break;}
                for(long iz=iz0;iz<iz1;iz++)for(long ix=ix0;ix<ix1;ix++){
                    visited++;
                    double x=ix*(double)cell,z=iz*(double)cell;
                    var patch=clipBox(clipped,x,z,x+cell,z+cell);
                    if(patch.size()<3||Math.abs(area(patch))<1e-9)continue;
                    var sample=height.sample((int)Math.floor(x+cell*.5),(int)Math.floor(z+cell*.5));
                    // A finer child might change height within a target cell.
                    if(sample==null||sample.lod()<lod||!Float.isFinite(sample.y()))continue;
                    var a=patch.getFirst();
                    for(int i=1;i+1<patch.size();i++){
                        var b=patch.get(i);var c=patch.get(i+1);
                        if(Math.abs(cross(a,b,c))<1e-9)continue;
                        if(out.size()+local.size()>=MAX_TRIANGLES){complete=false;break outer;}
                        local.add(new Triangle(a,b,c,sample.y(),region.color()));
                    }
                }
            }
            if(complete)out.addAll(local);else limited=true;
        }
        return new Result(List.copyOf(out),visited,limited);
    }
    private static List<Source> source(NamedRegion region){
        if(region.polygon()!=null)return RegionFill.triangles(region.polygon()).stream().map(t->new Source(new Point(t.a().x(),t.a().z()),new Point(t.b().x(),t.b().z()),new Point(t.c().x(),t.c().z()))).toList();
        var a=new Point(region.minX(),region.minZ());var b=new Point(region.maxX()+1.,region.minZ());
        var c=new Point(region.maxX()+1.,region.maxZ()+1.);var d=new Point(region.minX(),region.maxZ()+1.);
        return List.of(new Source(a,b,c),new Source(a,c,d));
    }
    private static List<Point> clipBox(List<Point> points,double minX,double minZ,double maxX,double maxZ){
        return clip(clip(clip(clip(points,0,minX,true),0,maxX,false),1,minZ,true),1,maxZ,false);
    }
    private static List<Point> clip(List<Point> points,int axis,double edge,boolean greater){
        if(points.isEmpty())return points;
        var out=new ArrayList<Point>(points.size()+1);Point a=points.getLast();
        for(var b:points){
            double av=axis==0?a.x():a.z(),bv=axis==0?b.x():b.z();
            boolean ai=greater?av>=edge:av<=edge,bi=greater?bv>=edge:bv<=edge;
            if(ai!=bi){
                double t=(edge-av)/(bv-av);
                out.add(axis==0?new Point(edge,a.z()+(b.z()-a.z())*t):new Point(a.x()+(b.x()-a.x())*t,edge));
            }
            if(bi)out.add(b);
            a=b;
        }
        return out;
    }
    private static double area(List<Point> p){
        double result=0;var a=p.getFirst();for(int i=1;i+1<p.size();i++)result+=cross(a,p.get(i),p.get(i+1));return result;
    }
    private static double cross(Point a,Point b,Point c){return (b.x()-a.x())*(c.z()-a.z())-(b.z()-a.z())*(c.x()-a.x());}
}
