package com.wanstu.cartograph.v4;
import java.util.*;

/** Clip outlines to the view and split at rendered grid cell boundaries.
 * Unknown/partial cells are holes, never interpolated across. Work is bounded
 * by attempted cells, including missing cells. Stored outlines are unchanged. */
public final class RegionDrape {
    private RegionDrape(){}
    public static final int MAX_CELLS=2048;
    public record Segment(double x0,double z0,double x1,double z1,float y,int color){}
    public record Join(double x,double z,float y0,float y1,int color){}
    public record Result(List<Segment> segments,List<Join> joins,int visited,boolean limited){}
    @FunctionalInterface public interface Height {SurfaceAnchor.Sample sample(int x,int z);}
    public static Result plan(List<NamedRegion> regions,MapProjection.Bounds b,int lod,int budget,Height height){
        if(lod<0||lod>10||budget<0||budget>MAX_CELLS)throw new IllegalArgumentException("Drape budget/LOD");
        var out=new ArrayList<Segment>();var joins=new ArrayList<Join>();int visited=0;
        double cell=1<<lod,w=b.maxX()-b.minX(),h=b.maxZ()-b.minZ();
        if(w<=0||h<=0)return new Result(List.of(),List.of(),0,false);
        for(var region:regions){
            if(!region.intersects(b))continue;
            double[][] rect={{region.minX(),region.minZ()},{region.maxX()+1.,region.minZ()},{region.maxX()+1.,region.maxZ()+1.},{region.minX(),region.maxZ()+1.}};
            var polygon=region.polygon();
            int n=polygon==null?4:polygon.points().size();
            for(int i=0;i<n;i++){
                int j=(i+1)%n;
                double x0=polygon==null?rect[i][0]:polygon.points().get(i).x(),z0=polygon==null?rect[i][1]:polygon.points().get(i).z();
                double x1=polygon==null?rect[j][0]:polygon.points().get(j).x(),z1=polygon==null?rect[j][1]:polygon.points().get(j).z();
                var clip=RegionLineClip.clip(x0-b.minX(),z0-b.minZ(),x1-b.minX(),z1-b.minZ(),w,h);
                if(clip==null)continue;
                x0=clip.x0()+b.minX();z0=clip.y0()+b.minZ();x1=clip.x1()+b.minX();z1=clip.y1()+b.minZ();
                double dx=x1-x0,dz=z1-z0;
                if(Math.hypot(dx,dz)<1e-8)continue;
                double t=0;Segment previous=null;
                while(t<1-1e-10){
                    if(visited==budget)return new Result(List.copyOf(out),List.copyOf(joins),visited,true);
                    double x=x0+t*dx,z=z0+t*dz;
                    double tx=next(x,dx,cell),tz=next(z,dz,cell);
                    double end=Math.min(1,t+Math.min(tx,tz));
                    if(end<=t+1e-12)end=Math.min(1,t+1e-10);
                    double mid=(t+end)/2;
                    visited++;
                    var sample=height.sample((int)Math.floor(x0+mid*dx),(int)Math.floor(z0+mid*dz));
                    // A finer clipped child can change height within this cell;
                    // omit rather than connect over unverified terrain.
                    if(sample!=null&&sample.lod()>=lod&&Float.isFinite(sample.y())){
                        var current=new Segment(x,z,x0+end*dx,z0+end*dz,sample.y(),region.color());
                        if(previous!=null&&Math.abs(previous.y()-current.y())>1e-4f)
                            joins.add(new Join(x,z,previous.y(),current.y(),region.color()));
                        // Merge adjacent coplanar sections on the same edge; avoids
                        // independent line endpoint rasterization at each grid seam.
                        if(previous!=null&&previous.y()==current.y()){
                            current=new Segment(previous.x0(),previous.z0(),current.x1(),current.z1(),current.y(),current.color());
                            out.set(out.size()-1,current);
                        }else out.add(current);
                        previous=current;
                    }else previous=null; // never join through unknown terrain
                    t=end;
                }
            }
        }
        return new Result(List.copyOf(out),List.copyOf(joins),visited,false);
    }
    private static double next(double at,double delta,double cell){
        if(delta==0)return Double.POSITIVE_INFINITY;
        double grid=at/cell;
        double boundary=delta>0?(Math.floor(grid+1e-9)+1)*cell:(Math.ceil(grid-1e-9)-1)*cell;
        return (boundary-at)/delta;
    }
}
