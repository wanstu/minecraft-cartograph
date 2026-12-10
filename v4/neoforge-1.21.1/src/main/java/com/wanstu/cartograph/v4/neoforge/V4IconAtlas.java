package com.wanstu.cartograph.v4.neoforge;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.wanstu.cartograph.v4.MapIcons;
import com.wanstu.cartograph.v4.PlayerHeading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** White-alpha padded atlas, one upload per session and one quad per symbol. */
final class V4IconAtlas implements AutoCloseable {
    private ResourceLocation id;
    private static final int[] TIERS={16,32,64};
    private static final int W=MapIcons.COLUMNS*68,H=MapIcons.rows()*(20+36+68)*4;
    private static int tierY(int edge){return edge==16?0:edge==32?MapIcons.rows()*20*4:MapIcons.rows()*56*4;}
    private static int tier(double physicalSize){return physicalSize<=20?16:physicalSize<=40?32:64;}
    private record Draw(MapIcons.Icon icon,double cx,double cy,int size,int argb,double cos,double sin,int bank){}
    private final List<Draw> pending=new ArrayList<>(256);
    private void ensure(){
        if(id!=null)return;
        boolean timing=Boolean.getBoolean("cartograph.v4.frameTiming");
        long started=timing?System.nanoTime():0;
        var image=new NativeImage(W,H,true);
        byte[] masks=loadMasks();
        int offset=0;
        for(int edge:TIERS){
            int stride=edge+4,bankHeight=MapIcons.rows()*stride;
            for(var icon:MapIcons.Icon.values()){
                int ox=icon.ordinal()%MapIcons.COLUMNS*stride+2,oy=tierY(edge)+icon.ordinal()/MapIcons.COLUMNS*stride+2;
                for(int bank=0;bank<2;bank++){
                    byte[] mask=Arrays.copyOfRange(masks,offset,offset+edge*edge);offset+=edge*edge;
                    int radius=Math.max(1,edge/32);
                    for(int y=0;y<edge;y++)for(int x=0;x<edge;x++){
                        int at=y*edge+x;
                        image.setPixelRGBA(ox+x,oy+bank*bankHeight+y,((mask[at]&255)<<24)|0xffffff);
                        int halo=0;
                        for(int dy=-radius;dy<=radius;dy++)for(int dx=-radius;dx<=radius;dx++){
                            if(dx*dx+dy*dy>radius*radius)continue;
                            int xx=x+dx,yy=y+dy;
                            if(xx<0||xx>=edge||yy<0||yy>=edge)continue;
                            halo=Math.max(halo,mask[yy*edge+xx]&255);
                        }
                        image.setPixelRGBA(ox+x,oy+(bank+2)*bankHeight+y,(halo<<24)|0xffffff);
                    }
                }
            }
        }
        long rasterized=timing?System.nanoTime():0;
        var texture=new DynamicTexture(image);texture.setFilter(true,false);
        id=Minecraft.getInstance().getTextureManager().register("cartograph_v4_icons",texture);
        if(timing)org.slf4j.LoggerFactory.getLogger("cartograph.v4.frames").info(
            "V4 icon atlas init (ns): raster={} texture={}",rasterized-started,System.nanoTime()-rasterized);
    }
    private static byte[] loadMasks(){
        int length=MapIcons.Icon.values().length*2*(16*16+32*32+64*64);
        try(var in=V4IconAtlas.class.getResourceAsStream("/cartograph-v4/icon-masks-hd.cv4")){
            if(in!=null){
                byte[] bytes=in.readNBytes(length+1);
                if(bytes.length==length)return bytes;
            }
        }catch(java.io.IOException ignored){}
        org.slf4j.LoggerFactory.getLogger("cartograph.v4.frames").warn("HD icon masks unavailable; using canonical vector fallback");
        byte[] result=new byte[length];int offset=0;
        for(int edge:TIERS)for(var icon:MapIcons.Icon.values())for(boolean hand:new boolean[]{false,true}){
            byte[] mask=MapIcons.raster(icon,hand,edge);
            System.arraycopy(mask,0,result,offset,mask.length);offset+=mask.length;
        }
        return result;
    }
    void draw(MapIcons.Icon icon,int cx,int cy,int size,int argb){
        if(size>0&&pending.size()<512)pending.add(new Draw(icon,cx,cy,size,argb,1,0,0));
    }
    void annotation(MapIcons.Icon icon,int cx,int cy,int size,int ink,int halo,boolean hand){
        if(size<1||pending.size()>510)return;
        int bank=hand?1:0;
        pending.add(new Draw(icon,cx,cy,size,halo,1,0,bank+2));
        pending.add(new Draw(icon,cx,cy,size,ink,1,0,bank));
    }
    void player(double cx,double cy,PlayerHeading.Direction direction){player(cx,cy,direction,PlayerHeading.SIZE);}
    void player(double cx,double cy,PlayerHeading.Direction direction,int size){
        if(pending.size()>510)return;
        // The masks point up in texture space. Rotate their tip to the projected heading.
        double cos=-direction.y(),sin=direction.x();
        pending.add(new Draw(MapIcons.Icon.PLAYER_BORDER,cx,cy,size,0xff20262d,cos,sin,0));
        pending.add(new Draw(MapIcons.Icon.PLAYER_FILL,cx,cy,size,0xffffd566,cos,sin,0));
    }
    private static void vertex(BufferBuilder b,org.joml.Matrix4f pose,Draw d,double x,double y,float u,float v){
        b.addVertex(pose,(float)(d.cx+x*d.cos-y*d.sin),(float)(d.cy+x*d.sin+y*d.cos),0)
            .setUv(u,v).setColor(d.argb);
    }
    void flush(GuiGraphics g){
        if(pending.isEmpty())return;
        ensure();g.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,id);RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();
        try{
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            var pose=g.pose().last().pose();
            double guiScale=Minecraft.getInstance().getWindow().getGuiScale();
            double poseScale=Math.hypot(pose.m00(),pose.m01());
            for(var d:pending){
                int edge=tier(d.size*guiScale*poseScale),stride=edge+4,bankHeight=MapIcons.rows()*stride;
                int ox=d.icon.ordinal()%MapIcons.COLUMNS*stride+2,oy=tierY(edge)+d.icon.ordinal()/MapIcons.COLUMNS*stride+2+d.bank*bankHeight;
                float u=ox/(float)W,v=oy/(float)H,u1=(ox+edge)/(float)W,v1=(oy+edge)/(float)H;
                double half=d.size*.5;
                vertex(b,pose,d,-half,half,u,v1);
                vertex(b,pose,d,half,half,u1,v1);
                vertex(b,pose,d,half,-half,u1,v);
                vertex(b,pose,d,-half,-half,u,v);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        }finally{pending.clear();RenderSystem.enableDepthTest();RenderSystem.disableBlend();}
    }
    @Override public void close(){pending.clear();if(id!=null){Minecraft.getInstance().getTextureManager().release(id);id=null;}}
}
