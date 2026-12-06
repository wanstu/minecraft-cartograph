package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.opengl.GL30;
import org.slf4j.LoggerFactory;

/** Resolution-only render pass. The original camera, logical coordinates,
 * geographic plan, and CPU hit tests remain untouched. HUD stays native. */
final class V5MapResolution implements AutoCloseable {
    private TextureTarget target;
    private boolean failed,applied;
    private int renderedWidth,renderedHeight;
    void draw(GuiGraphics g,int percent,Runnable terrain){
        Minecraft mc=Minecraft.getInstance();
        RenderTarget main=mc.getMainRenderTarget();
        g.flush();
        applied=percent==100;
        renderedWidth=main.viewWidth;renderedHeight=main.viewHeight;
        // Don't redirect foreign framebuffers (e.g. another mod's compositor).
        if(GlStateManager.getBoundFramebuffer()!=main.frameBufferId){terrain.run();return;}
        if(percent==100||failed){close();main.bindWrite(true);terrain.run();return;}
        var size=MapRenderQuality.target(main.viewWidth,main.viewHeight,percent,RenderSystem.maxSupportedTextureSize());
        if(size.width()==main.viewWidth&&size.height()==main.viewHeight){applied=true;close();main.bindWrite(true);terrain.run();return;}
        try{
            if(target==null||target.width!=size.width()||target.height!=size.height()){
                close();
                target=new TextureTarget(size.width(),size.height(),true,Minecraft.ON_OSX);
                target.setClearColor(36/255f,43/255f,48/255f,1);
            }
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
        }catch(RuntimeException ex){
            failed=true;close();main.bindWrite(true);
            LoggerFactory.getLogger("cartograph.v5.quality").warn("Map render target unavailable; using native resolution",ex);
            terrain.run();return;
        }
        try{
            terrain.run();g.flush();
            // Copy only terrain color, not its differently sized depth buffer.
            // Region terrain overlays were depth-tested within the terrain pass.
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,main.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0,0,target.viewWidth,target.viewHeight,0,0,main.viewWidth,main.viewHeight,
                GL30.GL_COLOR_BUFFER_BIT,GL30.GL_LINEAR);
            applied=true;renderedWidth=target.viewWidth;renderedHeight=target.viewHeight;
        }finally{
            main.bindWrite(true);
            RenderSystem.depthMask(true);RenderSystem.clear(GL30.GL_DEPTH_BUFFER_BIT,Minecraft.ON_OSX);
        }
    }
    boolean applied(){return applied;}
    String status(){return renderedWidth+" × "+renderedHeight+(failed?" (native fallback)":"");}
    @Override public void close(){
        if(target==null)return;
        int read=org.lwjgl.opengl.GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),draw=GlStateManager.getBoundFramebuffer();
        int deleted=target.frameBufferId;
        try{target.destroyBuffers();}finally{
            target=null;GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read==deleted?0:read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw==deleted?0:draw);
        }
    }
}
