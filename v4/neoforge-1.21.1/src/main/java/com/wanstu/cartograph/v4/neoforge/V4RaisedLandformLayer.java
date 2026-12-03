package com.wanstu.cartograph.v4.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import java.util.*;

/** Depth-tested hand-drawn symbols on actual observed raised surfaces. */
final class V4RaisedLandformLayer implements AutoCloseable {
    private List<MapRaster> retained=List.of();
    private MapRaster.Style style;
    private VertexBuffer buffer;
    private double originX,originZ;
    private int symbols,segments;
    private long uploads;
    void draw(GuiGraphics g,List<MapRaster> pages,MapRaster.Style style,MapCamera camera,int width,int height,double depthScale){
        if(pages.isEmpty()||camera.pixelsPerBlock()*(1<<pages.getFirst().key().lod())<3){close();return;}
        if(this.style!=style||!pages.equals(retained)){g.flush();rebuild(pages,style);}
        if(buffer==null)return;
        double[] m=MapTransform.coefficients(camera,originX,0,originZ,width,height,depthScale,true);
        m[11]+=.01;
        var affine=new org.joml.Matrix4f().set(
            (float)m[0],(float)m[4],(float)m[8],0,
            (float)m[1],(float)m[5],(float)m[9],0,
            (float)m[2],(float)m[6],(float)m[10],0,
            (float)m[3],(float)m[7],(float)m[11],1);
        var matrix=new org.joml.Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose()).mul(affine);
        g.flush();RenderSystem.setShaderColor(1,1,1,1);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
        buffer.bind();
        try{buffer.drawWithShader(matrix,RenderSystem.getProjectionMatrix(),GameRenderer.getPositionColorShader());}
        finally{VertexBuffer.unbind();RenderSystem.depthMask(true);}
    }
    private void rebuild(List<MapRaster> pages,MapRaster.Style style){
        close();retained=List.copyOf(pages);this.style=style;
        var plan=MapLandforms.plan(pages.stream().map(MapRaster::landforms).toList(),MapRaisedGlyphs.MAX_SYMBOLS);
        if(plan.isEmpty())return;
        var index=new HashMap<RegionPageStore.Key,MapRaster>();
        for(var page:pages)index.put(page.key(),page);
        var first=pages.getFirst().key();originX=first.x()*32.0*(1<<first.lod());originZ=first.z()*32.0*(1<<first.lod());
        var builder=Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
        for(var placed:plan){
            var k=placed.key();double cell=1<<k.lod(),bx=k.x()*32.0*cell-originX,bz=k.z()*32.0*cell-originZ;
            int count=MapRaisedGlyphs.emit(index.get(k),placed.symbol(),style,(x0,z0,x1,z1,y,color)->{
                builder.addVertex((float)(bx+x0*cell),y,(float)(bz+z0*cell)).setColor(color);
                builder.addVertex((float)(bx+x1*cell),y,(float)(bz+z1*cell)).setColor(color);
            });
            if(count>0){symbols++;segments+=count;}
        }
        var data=builder.build();if(data==null)return;
        var next=new VertexBuffer(VertexBuffer.Usage.STATIC);next.bind();
        try{next.upload(data);buffer=next;uploads++;}
        catch(RuntimeException|Error ex){next.close();throw ex;}finally{VertexBuffer.unbind();}
    }
    String status(){return "Raised relief "+symbols+" | segments "+segments+" | VBO "+uploads;}
    @Override public void close(){if(buffer!=null){buffer.close();buffer=null;}retained=List.of();symbols=segments=0;style=null;}
}
