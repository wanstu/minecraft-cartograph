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
    private static final int EDGE=MapIcons.SIZE,STRIDE=EDGE+4,W=MapIcons.COLUMNS*STRIDE,BANK=MapIcons.rows()*STRIDE,H=BANK*4;
    private record Draw(MapIcons.Icon icon,double cx,double cy,int size,int argb,double cos,double sin,int bank){}
    private final List<Draw> pending=new ArrayList<>(256);
    private void ensure(){
        if(id!=null)return;
        boolean timing=Boolean.getBoolean("cartograph.v4.frameTiming");
        long started=timing?System.nanoTime():0;
        byte[] masks=loadMasks();
        var image=new NativeImage(W,H,true);
        for(var icon:MapIcons.Icon.values()){
            int offset=icon.ordinal()*EDGE*EDGE,ox=icon.ordinal()%MapIcons.COLUMNS*STRIDE+2,oy=icon.ordinal()/MapIcons.COLUMNS*STRIDE+2;
            byte[] hand=MapIcons.raster(icon,true);
            for(int y=0;y<EDGE;y++)for(int x=0;x<EDGE;x++){
                int at=y*EDGE+x;
                image.setPixelRGBA(ox+x,oy+y,((masks[offset+at]&255)<<24)|0xffffff);
                image.setPixelRGBA(ox+x,oy+BANK+y,((hand[at]&255)<<24)|0xffffff);
                for(int bank=0;bank<2;bank++){
                    int halo=0;
                    for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                        int xx=x+dx,yy=y+dy;
                        if(xx<0||xx>=EDGE||yy<0||yy>=EDGE)continue;
                        int sample=bank==0?masks[offset+yy*EDGE+xx]&255:hand[yy*EDGE+xx]&255;
                        halo=Math.max(halo,sample);
                    }
                    image.setPixelRGBA(ox+x,oy+(bank+2)*BANK+y,(halo<<24)|0xffffff);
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
        int length=MapIcons.Icon.values().length*EDGE*EDGE;
        // Private bundled resource, independent of the user's resource packs.
        try(var in=V4IconAtlas.class.getResourceAsStream("/cartograph-v4/icon-masks.cv4")){
            if(in!=null){
                byte[] bytes=in.readNBytes(length+1);
                if(bytes.length==length)return bytes;
            }
        }catch(java.io.IOException ignored){}
        org.slf4j.LoggerFactory.getLogger("cartograph.v4.frames").warn("V4 bundled icon masks unavailable; using vector fallback");
        byte[] result=new byte[length];
        for(var icon:MapIcons.Icon.values())
            System.arraycopy(MapIcons.raster(icon),0,result,icon.ordinal()*EDGE*EDGE,EDGE*EDGE);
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
            for(var d:pending){
                int ox=d.icon.ordinal()%MapIcons.COLUMNS*STRIDE+2,oy=d.icon.ordinal()/MapIcons.COLUMNS*STRIDE+2+d.bank*BANK;
                float u=ox/(float)W,v=oy/(float)H,u1=(ox+EDGE)/(float)W,v1=(oy+EDGE)/(float)H;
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
