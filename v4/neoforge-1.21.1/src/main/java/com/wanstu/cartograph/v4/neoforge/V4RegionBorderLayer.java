package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import java.util.*;

final class V4RegionBorderLayer implements AutoCloseable{
    private VertexBuffer buffer,fillBuffer;
    private Object terrain;
    private NamedRegionStore.Snapshot snapshot;
    private MapProjection.Bounds bounds;
    private int lod=-1,segments;
    private MapRaster.Style style;
    private boolean limited,fillLimited,showFill;
    private int fillTriangles;
    private double originX,originZ;
    String status(){return "Region edges "+segments+" | fill "+fillTriangles+(limited||fillLimited?" | limited":"");}
    void draw(GuiGraphics g,NamedRegionStore.Snapshot next,Object parts,MapCamera camera,MapProjection.Bounds view,
              int targetLod,int width,int height,double depthScale,boolean fill,MapRaster.Style nextStyle,RegionDrape.Height sample){
        if(!Objects.equals(snapshot,next)||!Objects.equals(terrain,parts)||!Objects.equals(bounds,view)||lod!=targetLod||showFill!=fill||style!=nextStyle){
            close();snapshot=next;terrain=parts;bounds=view;lod=targetLod;showFill=fill;style=nextStyle;originX=camera.x();originZ=camera.z();
            var regions=next.active().stream().filter(r->r.intersects(view))
                .sorted(Comparator.comparingLong(NamedRegion::area).reversed().thenComparing(NamedRegion::id)).limit(64).toList();
            var result=RegionDrape.plan(regions,view,lod,RegionDrape.MAX_CELLS,sample);
            segments=result.segments().size()+result.joins().size();limited=result.limited();
            if(fill){
                var surface=RegionSurfaceFill.plan(regions,view,lod,RegionSurfaceFill.MAX_VISITS,sample);
                fillTriangles=surface.triangles().size();fillLimited=surface.limited();
                if(fillTriangles>0){
                    var b=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
                    for(var t:surface.triangles()){
                        for(var p:List.of(t.a(),t.b(),t.c()))b.addVertex((float)(p.x()-originX),t.y(),(float)(p.z()-originZ)).setColor(MapAnnotationStyle.regionFill(style,t.color(),p.x(),p.z()));
                    }
                    fillBuffer=upload(b);
                }
            }
            if(segments>0){
                originX=camera.x();originZ=camera.z();
                var builder=Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
                for(var s:result.segments()){
                    int c=MapAnnotationStyle.regionEdge(style,s.color());
                    float y=s.y();
                    builder.addVertex((float)(s.x0()-originX),y,(float)(s.z0()-originZ)).setColor(c);
                    builder.addVertex((float)(s.x1()-originX),y,(float)(s.z1()-originZ)).setColor(c);
                }
                for(var join:result.joins()){
                    int c=MapAnnotationStyle.regionEdge(style,join.color());
                    builder.addVertex((float)(join.x()-originX),join.y0(),(float)(join.z()-originZ)).setColor(c);
                    builder.addVertex((float)(join.x()-originX),join.y1(),(float)(join.z()-originZ)).setColor(c);
                }
                var data=builder.build();
                if(data!=null){var v=new VertexBuffer(VertexBuffer.Usage.STATIC);v.bind();
                    try{v.upload(data);buffer=v;}catch(RuntimeException|Error ex){v.close();throw ex;}finally{VertexBuffer.unbind();}
                }
            }
        }
        if(buffer==null&&fillBuffer==null)return;
        double[] m=MapTransform.coefficients(camera,originX,0,originZ,width,height,depthScale,true);
        // Match contour overlay bias: keep screen coordinates on the actual
        // ground and move only the depth value, to avoid coplanar z fighting.
        m[11]+=.01;
        var affine=new org.joml.Matrix4f().set(
            (float)m[0],(float)m[4],(float)m[8],0,(float)m[1],(float)m[5],(float)m[9],0,
            (float)m[2],(float)m[6],(float)m[10],0,(float)m[3],(float)m[7],(float)m[11],1);
        var matrix=new org.joml.Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose()).mul(affine);
        g.flush();RenderSystem.setShaderColor(1,1,1,1);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
        try{
            if(fillBuffer!=null){
                fillBuffer.bind();fillBuffer.drawWithShader(matrix,RenderSystem.getProjectionMatrix(),GameRenderer.getPositionColorShader());
            }
            if(buffer!=null){
                buffer.bind();buffer.drawWithShader(matrix,RenderSystem.getProjectionMatrix(),GameRenderer.getPositionColorShader());
            }
        }finally{VertexBuffer.unbind();RenderSystem.depthMask(true);}
    }
    private static VertexBuffer upload(BufferBuilder builder){
        var data=builder.build();if(data==null)return null;
        var v=new VertexBuffer(VertexBuffer.Usage.STATIC);v.bind();
        try{v.upload(data);return v;}catch(RuntimeException|Error ex){v.close();throw ex;}finally{VertexBuffer.unbind();}
    }
    public void close(){if(buffer!=null){buffer.close();buffer=null;}if(fillBuffer!=null){fillBuffer.close();fillBuffer=null;}snapshot=null;terrain=null;bounds=null;lod=-1;segments=fillTriangles=0;limited=fillLimited=false;}
}
