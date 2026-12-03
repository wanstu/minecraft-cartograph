package com.wanstu.cartograph.v4;
/** Soft bank ink is confined to the two exact observed cells touching a run.
 * Geometry is style-independent; color is applied in the retained GPU draw. */
public final class MapShorelineInk {
    private MapShorelineInk(){}
    public static final double HALF_WIDTH=.38;
    @FunctionalInterface public interface Vertex {void add(double x,double z,int alpha);}
    public static void emit(MapShorelines.Run r,Vertex v){
        double dx=r.x1()-r.x0(),dz=r.z1()-r.z0();
        if((dx==0)==(dz==0))throw new IllegalArgumentException("Expected axis-aligned shoreline run");
        double nx=dx==0?HALF_WIDTH:0,nz=dz==0?HALF_WIDTH:0;
        quad(r,v,-nx,-nz,0,0,0,105);
        quad(r,v,0,0,nx,nz,105,0);
    }
    private static void quad(MapShorelines.Run r,Vertex v,double ax,double az,double bx,double bz,int a,int b){
        v.add(r.x0()+ax,r.z0()+az,a);v.add(r.x1()+ax,r.z1()+az,a);
        v.add(r.x1()+bx,r.z1()+bz,b);v.add(r.x0()+bx,r.z0()+bz,b);
    }
}
