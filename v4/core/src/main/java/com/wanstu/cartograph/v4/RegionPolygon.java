package com.wanstu.cartograph.v4;
import java.util.*;

/** Immutable simple horizontal polygon, on block-grid vertices. No duplicated closing vertex.
 * Geometry validation is bounded at construction; reads use the precomputed extent and label anchor. */
public final class RegionPolygon {
    public static final int MAX_VERTICES=128, LIMIT=30_000_000;
    public record Point(int x,int z){
        public Point{
            if(Math.abs((long)x)>LIMIT||Math.abs((long)z)>LIMIT)throw new IllegalArgumentException("Region vertex outside world");
        }
    }
    private final List<Point> points;
    private final int minX,minZ,maxX,maxZ;
    private final long twiceArea;
    private final double centerX,centerZ;
    public RegionPolygon(List<Point> vertices){
        points=List.copyOf(vertices);
        int n=points.size();
        if(n<3||n>MAX_VERTICES||new HashSet<>(points).size()!=n)throw new IllegalArgumentException("Region vertex count/duplicates");
        int x0=Integer.MAX_VALUE,z0=x0,x1=Integer.MIN_VALUE,z1=x1;
        long area=0;
        for(int i=0;i<n;i++){
            var a=points.get(i);var b=points.get((i+1)%n);var c=points.get((i+2)%n);
            x0=Math.min(x0,a.x());x1=Math.max(x1,a.x());z0=Math.min(z0,a.z());z1=Math.max(z1,a.z());
            area+=(long)a.x()*b.z()-(long)a.z()*b.x();
            if(cross(a,b,c)==0&&((long)(b.x()-a.x())*(c.x()-b.x())+(long)(b.z()-a.z())*(c.z()-b.z()))<0)
                throw new IllegalArgumentException("Region boundary reverses");
        }
        if(area==0)throw new IllegalArgumentException("Region area is zero");
        for(int i=0;i<n;i++)for(int j=i+1;j<n;j++){
            if(j==i+1||i==0&&j==n-1)continue;
            if(intersects(points.get(i),points.get((i+1)%n),points.get(j),points.get((j+1)%n)))
                throw new IllegalArgumentException("Region boundary intersects itself");
        }
        minX=x0;minZ=z0;maxX=x1;maxZ=z1;twiceArea=Math.abs(area);
        // A horizontal line halfway across the vertical extent, never through a vertex,
        // yields an interior label even for concave regions (centroid can be outside).
        centerZ=Math.floor((minZ+(double)maxZ)/2.0)+.5;
        var crossings=new ArrayList<Double>();
        for(int i=0;i<n;i++){
            var a=points.get(i);var b=points.get((i+1)%n);
            if((a.z()>centerZ)!=(b.z()>centerZ))
                crossings.add(a.x()+(centerZ-a.z())*(b.x()-(double)a.x())/(b.z()-(double)a.z()));
        }
        crossings.sort(Double::compare);
        double widest=-1,anchor=minX;
        for(int i=0;i+1<crossings.size();i+=2){
            double l=crossings.get(i),r=crossings.get(i+1);
            if(r-l>widest){widest=r-l;anchor=(l+r)/2;}
        }
        if(widest<=0)throw new IllegalArgumentException("Region has no interior");
        centerX=anchor;
    }
    private static long cross(Point a,Point b,Point c){
        return (long)(b.x()-a.x())*(c.z()-a.z())-(long)(b.z()-a.z())*(c.x()-a.x());
    }
    private static boolean between(Point a,Point b,Point c){
        return c.x()>=Math.min(a.x(),b.x())&&c.x()<=Math.max(a.x(),b.x())&&c.z()>=Math.min(a.z(),b.z())&&c.z()<=Math.max(a.z(),b.z());
    }
    private static boolean intersects(Point a,Point b,Point c,Point d){
        long x=cross(a,b,c),y=cross(a,b,d),u=cross(c,d,a),v=cross(c,d,b);
        if(x==0&&between(a,b,c)||y==0&&between(a,b,d)||u==0&&between(c,d,a)||v==0&&between(c,d,b))return true;
        return (x<0&&y>0||x>0&&y<0)&&(u<0&&v>0||u>0&&v<0);
    }
    public List<Point> points(){return points;}
    public int minX(){return minX;} public int minZ(){return minZ;}
    public int maxX(){return maxX;} public int maxZ(){return maxZ;}
    public double centerX(){return centerX;} public double centerZ(){return centerZ;}
    public long twiceArea(){return twiceArea;}
    public long area(){return (twiceArea+1)/2;}
    public boolean contains(double x,double z){
        if(!Double.isFinite(x)||!Double.isFinite(z)||x<minX||x>maxX||z<minZ||z>maxZ)return false;
        boolean inside=false;
        for(int i=0,j=points.size()-1;i<points.size();j=i++){
            var a=points.get(j);var b=points.get(i);
            if((b.x()-(double)a.x())*(z-a.z())-(b.z()-(double)a.z())*(x-a.x())==0
                &&x>=Math.min(a.x(),b.x())&&x<=Math.max(a.x(),b.x())&&z>=Math.min(a.z(),b.z())&&z<=Math.max(a.z(),b.z()))return true;
            if((a.z()>z)!=(b.z()>z)&&x<a.x()+(z-a.z())*(b.x()-(double)a.x())/(b.z()-(double)a.z()))inside=!inside;
        }
        return inside;
    }
    @Override public boolean equals(Object o){return o instanceof RegionPolygon p&&points.equals(p.points);}
    @Override public int hashCode(){return points.hashCode();}
    @Override public String toString(){return points.toString();}
}
