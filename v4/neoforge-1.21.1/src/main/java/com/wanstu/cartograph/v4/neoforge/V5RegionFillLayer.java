package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import java.util.*;

/** Flat map ink: one bounded triangle batch, cached by immutable region snapshot. */
final class V5RegionFillLayer {
    private NamedRegionStore.Snapshot cached;
    private final Map<UUID,List<RegionFill.Triangle>> triangles=new HashMap<>();
    private static final int MAX_VISIBLE=64;
    void draw(GuiGraphics g,NamedRegionStore.Snapshot snapshot,MapCamera camera,MapProjection projection,
              int width,int height,UUID excluded,RegionPolygon draft,int draftColor,double lift,MapRaster.Style style){
        if(camera.elevationDegrees()!=90)return;
        if(cached!=snapshot){cached=snapshot;triangles.clear();}
        var bounds=projection.bounds(width,height,camera.y(),camera.y());
        var visible=snapshot==null?List.<NamedRegion>of():snapshot.active().stream()
            .filter(r->!r.id().equals(excluded)&&r.intersects(bounds))
            .sorted(Comparator.comparingLong(NamedRegion::area).reversed().thenComparing(NamedRegion::id)).limit(MAX_VISIBLE).toList();
        // Flat regions stay translucent; visual style is independent of stored polygon geometry.
        if(visible.isEmpty()&&draft==null)return;
        g.flush();RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.disableCull();
        try{
            var builder=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            var pose=g.pose().last().pose();
            for(var region:visible){
                int color=region.color();
                if(region.polygon()==null){
                    double x0=region.minX(),x1=region.maxX()+1.,z0=region.minZ(),z1=region.maxZ()+1.;
                    styledVertex(builder,pose,camera,width,height,x0,z0,color,style);styledVertex(builder,pose,camera,width,height,x1,z0,color,style);styledVertex(builder,pose,camera,width,height,x1,z1,color,style);
                    styledVertex(builder,pose,camera,width,height,x0,z0,color,style);styledVertex(builder,pose,camera,width,height,x1,z1,color,style);styledVertex(builder,pose,camera,width,height,x0,z1,color,style);
                }else for(var t:triangles.computeIfAbsent(region.id(),id->RegionFill.triangles(region.polygon())))
                    for(var p:List.of(t.a(),t.b(),t.c()))styledVertex(builder,pose,camera,width,height,p.x(),p.z(),color,style);
            }
            if(draft!=null)for(var t:RegionFill.triangles(draft))triangle(builder,pose,camera,width,height,t,MapAnnotationMotion.alpha(draftColor,64));
            var mesh=builder.build();if(mesh!=null)BufferUploader.drawWithShader(mesh);
        }finally{RenderSystem.enableCull();RenderSystem.enableDepthTest();RenderSystem.disableBlend();}
    }
    private static void triangle(BufferBuilder b,org.joml.Matrix4f pose,MapCamera camera,int width,int height,RegionFill.Triangle t,int color){
        for(var p:List.of(t.a(),t.b(),t.c()))vertex(b,pose,camera,width,height,p.x(),p.z(),color);
    }
    private static void styledVertex(BufferBuilder b,org.joml.Matrix4f pose,MapCamera camera,int width,int height,double x,double z,int rgb,MapRaster.Style style){
        vertex(b,pose,camera,width,height,x,z,MapAnnotationStyle.regionFill(style,rgb,x,z));
    }
    private static void vertex(BufferBuilder b,org.joml.Matrix4f pose,MapCamera camera,int width,int height,double x,double z,int color){
        var p=camera.project(new MapCamera.World(x,camera.y(),z));
        b.addVertex(pose,(float)(width/2.+p.x()),(float)(height/2.+p.y()),0).setColor(color);
    }
}
