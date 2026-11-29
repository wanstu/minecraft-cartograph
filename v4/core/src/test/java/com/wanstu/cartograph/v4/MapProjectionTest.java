package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapProjectionTest{
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    public static void main(String[] args){
        var flat=new MapCamera(-17,72,35,.5,0,90);
        check(new MapProjection(flat).plan(960,540,-64,320,384).equals(MapViewport.plan(-17,35,.5,960,540,384)),"north-up parity");
        Random r=new Random(27);
        for(int i=0;i<2000;i++){
            var c=new MapCamera(r.nextInt(-29_000_000,29_000_000),70,r.nextInt(-29_000_000,29_000_000),.01+r.nextDouble()*8,r.nextDouble()*360,30+r.nextDouble()*60);
            var p=new MapProjection(c);var bounds=p.bounds(960,540,-64,320);var plan=p.plan(960,540,-64,320,64);
            double x=r.nextDouble()*960-480,z=r.nextDouble()*540-270,y=r.nextDouble()*384-64;
            var w=c.atHeight(x,z,y);
            var original=c.project(w);var fast=p.project(w.x(),w.y(),w.z());
            check(Math.abs(original.x()-fast.x())<1e-7&&Math.abs(original.y()-fast.y())<1e-7&&Math.abs(original.depth()-fast.depth())<1e-7,"projection parity");
            check(w.x()>=bounds.minX()&&w.x()<=bounds.maxX()&&w.z()>=bounds.minZ()&&w.z()<=bounds.maxZ(),"conservative bounds");
            long size=32L<<plan.lod();
            var key=new RegionPageStore.Key(plan.lod(),(int)Math.floor(w.x()/size),(int)Math.floor(w.z()/size));
            check(plan.keys().size()<=64&&plan.keys().contains(key),"bounded actual visibility");
        }
        var limitCache=new MapProjection.MinimumScaleCache();
        var initial=new MapCamera(17,72,35,4,15,45);
        var previous=new MapProjection(initial).plan(960,540,-64,320,64);
        int retained=0;
        for(int i=0;i<1000;i++){
            var moved=new MapCamera(initial.x()+i*.00001,initial.y(),initial.z(),4,15,45);
            var projection=new MapProjection(moved);
            var fresh=projection.plan(960,540,-64,320,64);
            var reused=fresh.reuse(previous);
            check(reused.equals(fresh),"plan content and priority identical");
            if(reused==previous)retained++;
            previous=reused;
            check(limitCache.get(moved,960,540,-64,320,64)==projection.minimumScale(960,540,-64,320,64),"translated limit parity");
        }
        check(retained>990,"small pans retain stable ordered plan");
        var a=new RegionPageStore.Key(0,0,0);var b=new RegionPageStore.Key(0,1,0);
        var ordered=new MapViewport.Plan(0,List.of(a,b));
        var reversed=new MapViewport.Plan(0,List.of(b,a));
        check(reversed.reuse(ordered)==reversed,"priority change invalidates identity");
        for(int pitch:new int[]{30,45,60,90})for(int yaw:new int[]{0,45,90})
            for(int width:new int[]{320,3840})for(int height:new int[]{240,2160})
                for(int maxY:new int[]{320,512})for(int budget:new int[]{64,384}){
                    var c=new MapCamera(1,64,2,1,yaw,pitch);
                    check(limitCache.get(c,width,height,-64,maxY,budget)==new MapProjection(c).minimumScale(width,height,-64,maxY,budget),"limit dependency invalidation");
                }
        System.out.println("PASS: stable ordered plans reused "+retained+"/1000 small pans; zoom limit parity and priority invalidation");
        int count=0;
        for(int[] size:new int[][]{{480,248},{1920,991},{3840,2160},{7680,2160},{320,1600}})
            for(int pitch:new int[]{30,45,60,90})for(int yaw=0;yaw<360;yaw+=5)
                for(int pos:new int[]{-29999999,-1869,0,32767,29999999}){
                    var c=new MapCamera(pos,70,10781,3.0/1024,yaw,pitch);
                    int max=pitch==90?384:64;
                    double limit=new MapProjection(c).minimumScale(size[0],size[1],-64,320,max);
                    var safe=new MapCamera(c.x(),c.y(),c.z(),Math.max(c.pixelsPerBlock(),limit),yaw,pitch);
                    var plan=new MapProjection(safe).plan(size[0],size[1],-64,320,max);
                    check(plan.keys().size()<=max,"extreme zoom, rotation, tilt and resize");
                    count++;
                }
        System.out.println("PASS: flat viewport parity, 2000 rotated/tilted projection cases and "+count+" extreme zoom cases");
    }
}
