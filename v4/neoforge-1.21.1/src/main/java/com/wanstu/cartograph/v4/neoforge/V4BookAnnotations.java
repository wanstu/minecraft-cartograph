package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import java.util.*;

/** Shared-world, read-only annotation overlay inside the physical page aperture. */
final class V4BookAnnotations {
    private MapBookPageLayout.Bounds bounds;
    private MarkerStore.Snapshot markers;
    private NamedRegionStore.Snapshot regions;
    private int mask=-1;
    private long categories=-1;
    private MapBookAnnotations.Plan plan;
    private final List<Rect> occupied=new ArrayList<>();
    private record Rect(int x,int y,int w,int h){
        boolean overlaps(Rect r){return x<r.x+r.w&&r.x<x+w&&y<r.y+r.h&&r.y<y+h;}
    }
    private record Label(String name,int x,int y,int color){}
    private final Map<Rect,UUID> hitMarkers=new LinkedHashMap<>();
    void clearHits(){hitMarkers.clear();}
    UUID hit(double x,double y){
        for(var e:hitMarkers.entrySet()){var r=e.getKey();if(x>=r.x()&&x<r.x()+r.w()&&y>=r.y()&&y<r.y()+r.h())return e.getValue();}
        return null;
    }
    private int drawnMarkers,drawnNames;
    String status(){return drawnMarkers+" markers / "+drawnNames+" names";}
    void draw(GuiGraphics g,Font font,V4MapSession session,MapBookPageLayout.Bounds b,int x,int y,int side,long surveyed,Set<UUID> glowing){
        int m=session.layers.mask();long c=session.layers.markerVisibilityRevision();
        if(plan==null||!b.equals(bounds)||markers!=session.markers.snapshot||regions!=session.regions.snapshot||m!=mask||c!=categories){
            bounds=b;markers=session.markers.snapshot;regions=session.regions.snapshot;mask=m;categories=c;
            plan=MapBookAnnotations.plan(b,markers,regions,session.layers);
        }
        double scale=side/128.;
        occupied.clear();hitMarkers.clear();drawnMarkers=drawnNames=0;
        for(var edge:plan.edges()){
            var s=edge.line();double dx=(s.x1()-s.x0())*scale,dy=(s.y1()-s.y0())*scale;
            g.pose().pushPose();
            try{
                g.pose().translate(x+s.x0()*scale,y+s.y0()*scale,0);
                g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float)Math.atan2(dy,dx)));
                g.fill(0,-1,Math.max(1,(int)Math.ceil(Math.hypot(dx,dy))),1,0xd0000000|edge.color());
            }finally{g.pose().popPose();}
        }
        var labels=new ArrayList<Label>();
        int size=10,r=6;
        for(var marker:plan.markers()){
            if(!MapBookGlow.surveyed(b,surveyed,marker.x(),marker.z()))continue;
            int px=x+(int)Math.round((marker.x()+.5-b.minX())*scale),py=y+(int)Math.round((marker.z()+.5-b.minZ())*scale);
            // Keep edge markers in the page, without admitting outside-page markers.
            px=Math.max(x+r,Math.min(x+side-r,px));py=Math.max(y+r,Math.min(y+side-r,py));
            var hit=new Rect(px-r,py-r,2*r,2*r);
            if(!reserve(hit,x,y,side))continue;
            hitMarkers.put(hit,marker.id());
            boolean glow=glowing.contains(marker.id());
            if(glow)g.fill(px-r-1,py-r-1,px+r+1,py+r+1,0xfff9d66b);
            g.fill(px-r,py-r,px+r,py+r,0xc51b2228);
            session.icons.draw(MapIcons.marker(marker.icon()),px,py,size,0xff000000|marker.color());
            labels.add(new Label(marker.name(),px,py+r+2,glow?0xffffe88c:0xfff2f5f7));drawnMarkers++;
        }
        for(var label:labels)label(g,font,label,x,y,side);
        for(var region:plan.names()){
            int px=x+(int)Math.round((region.centerX()-b.minX())*scale),py=y+(int)Math.round((region.centerZ()-b.minZ())*scale);
            if(Math.max(region.maxX()-(double)region.minX()+1,region.maxZ()-(double)region.minZ()+1)*scale<18)continue;
            for(int offset:new int[]{0,-14,14,-28,28}){
                if(label(g,font,new Label(region.name(),px,py-4+offset,0xff000000|region.color()),x,y,side)){drawnNames++;break;}
            }
        }
    }
    private boolean label(GuiGraphics g,Font font,Label l,int x,int y,int side){
        String text=font.plainSubstrByWidth(l.name(),Math.max(0,side-8));
        if(text.isEmpty())return false;
        int w=font.width(text),h=font.lineHeight,left=Math.max(x+2,Math.min(x+side-w-2,l.x()-w/2));
        if(!reserve(new Rect(left-1,l.y()-1,w+2,h+2),x,y,side))return false;
        g.fill(left-1,l.y()-1,left+w+1,l.y()+h+1,0xb021292f);
        g.drawString(font,text,left,l.y(),l.color(),false);return true;
    }
    private boolean reserve(Rect r,int x,int y,int side){
        if(r.x()<x||r.y()<y||r.x()+r.w()>x+side||r.y()+r.h()>y+side||occupied.stream().anyMatch(r::overlaps))return false;
        occupied.add(r);return true;
    }
}
