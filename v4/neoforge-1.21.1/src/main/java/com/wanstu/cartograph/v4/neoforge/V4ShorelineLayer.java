package com.wanstu.cartograph.v4.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import java.util.*;

/** Flat hand-drawn water boundary overlay; geometry uses the exact visible terrain only. */
final class V4ShorelineLayer implements AutoCloseable {
    private List<MapShorelines> retained=List.of();
    private VertexBuffer buffer,bank;
    private double originX,originZ;
    private int segments;
    private long uploads;
    private boolean limited;
    static boolean supported(MapRaster.Style style){
        return style==MapRaster.Style.HAND_MODERN||style==MapRaster.Style.HAND_ANCIENT||style==MapRaster.Style.HAND_ANIME;
    }
    void draw(GuiGraphics graphics,List<MapShorelines> pages,MapRaster.Style style,MapCamera camera,int width,int height){
        if(!pages.equals(retained)){graphics.flush();rebuild(pages);}
        if(buffer==null)return;
        double[] m=MapTransform.coefficients(camera,originX,0,originZ,width,height,1,false);
        var affine=new org.joml.Matrix4f().set(
            (float)m[0],(float)m[4],(float)m[8],0,
            (float)m[1],(float)m[5],(float)m[9],0,
            (float)m[2],(float)m[6],(float)m[10],0,
            (float)m[3],(float)m[7],(float)m[11],1);
        var matrix=new org.joml.Matrix4f(RenderSystem.getModelViewMatrix()).mul(graphics.pose().last().pose()).mul(affine);
        int color=MapThemeInk.shoreColor(style);
        graphics.flush();
        RenderSystem.setShaderColor(((color>>>16)&255)/255f,((color>>>8)&255)/255f,(color&255)/255f,(color>>>24)/255f);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();
        try{
            // At overview scales the bank would be subpixel. Keep the exact
            // centerline and avoid an unnecessary additional draw.
            if(bank!=null&&camera.pixelsPerBlock()*(1<<pages.getFirst().key().lod())>=3){
                RenderSystem.disableCull();
                try{bank.bind();bank.drawWithShader(matrix,RenderSystem.getProjectionMatrix(),GameRenderer.getPositionColorShader());}
                finally{RenderSystem.enableCull();}
            }
            buffer.bind();buffer.drawWithShader(matrix,RenderSystem.getProjectionMatrix(),GameRenderer.getPositionColorShader());
        }finally{VertexBuffer.unbind();RenderSystem.setShaderColor(1,1,1,1);RenderSystem.enableDepthTest();RenderSystem.disableBlend();}
    }
    private void rebuild(List<MapShorelines> pages){
        releaseBuffers();
        retained=List.copyOf(pages);segments=0;limited=false;
        if(pages.isEmpty())return;
        var plan=MapShorelines.plan(pages,MapShorelines.MAX_SEGMENTS);
        for(var p:plan){segments+=p.runs().size();limited|=p.limited();}
        if(segments==0)return;
        var first=pages.getFirst().key();originX=first.x()*32.0*(1<<first.lod());originZ=first.z()*32.0*(1<<first.lod());
        var builder=Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
        for(var p:plan){
            var k=p.key();double cell=1<<k.lod(),bx=k.x()*32*cell-originX,bz=k.z()*32*cell-originZ;
            for(var run:p.runs()){
                builder.addVertex((float)(bx+run.x0()*cell),0,(float)(bz+run.z0()*cell)).setColor(255,255,255,255);
                builder.addVertex((float)(bx+run.x1()*cell),0,(float)(bz+run.z1()*cell)).setColor(255,255,255,255);
            }
        }
        var data=builder.build();
        if(data==null)return;
        var next=new VertexBuffer(VertexBuffer.Usage.STATIC);next.bind();
        try{next.upload(data);buffer=next;uploads++;}
        catch(RuntimeException|Error ex){next.close();throw ex;}
        finally{VertexBuffer.unbind();}
        // A second bounded retained buffer provides a soft, locally observed
        // bank stroke. The same geometry serves all hand-drawn themes.
        var ink=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        for(var p:plan){
            var k=p.key();double cell=1<<k.lod(),bx=k.x()*32*cell-originX,bz=k.z()*32*cell-originZ;
            for(var run:p.runs())MapShorelineInk.emit(run,(x,z,a)->
                ink.addVertex((float)(bx+x*cell),0,(float)(bz+z*cell)).setColor(255,255,255,a));
        }
        var inkData=ink.build();
        if(inkData!=null){
            var nextInk=new VertexBuffer(VertexBuffer.Usage.STATIC);nextInk.bind();
            try{nextInk.upload(inkData);bank=nextInk;}
            catch(RuntimeException|Error ex){nextInk.close();releaseBuffers();throw ex;}
            finally{VertexBuffer.unbind();}
        }
    }
    private void releaseBuffers(){
        if(buffer!=null){buffer.close();buffer=null;}
        if(bank!=null){bank.close();bank=null;}
    }
    String status(){return "Shore "+segments+" | VBO "+uploads+(limited?" | limited":"");}
    @Override public void close(){releaseBuffers();retained=List.of();segments=0;limited=false;}
}
