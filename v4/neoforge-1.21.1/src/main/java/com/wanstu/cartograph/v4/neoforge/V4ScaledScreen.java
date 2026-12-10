package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapDisplaySettings;
import com.wanstu.cartograph.v4.MapUiPalette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Local scale for native annotation widgets; Minecraft's global GUI scale stays untouched. */
abstract class V4ScaledScreen extends Screen {
    private final java.util.function.Supplier<MapDisplaySettings> settings;
    protected MapDisplaySettings.Ui ui;
    V4ScaledScreen(V4MapScreen map,Component title){this(map::displaySettings,title);}
    V4ScaledScreen(java.util.function.Supplier<MapDisplaySettings> settings,Component title){super(title);this.settings=settings;}
    @Override protected final void init(){font=V5Fonts.ui();ui=layoutUi(settings.get());initUi();}
    protected MapDisplaySettings.Ui layoutUi(MapDisplaySettings settings){return MapDisplaySettings.Ui.of(settings,width,height);}
    protected final MapDisplaySettings.Ui managerUi(MapDisplaySettings settings){return MapDisplaySettings.Ui.fit(settings,width,height,com.wanstu.cartograph.v4.MapManagerLayout.MIN_WIDTH,com.wanstu.cartograph.v4.MapManagerLayout.MIN_HEIGHT);}
    protected abstract void initUi();
    protected void backdrop(GuiGraphics g,float partial){g.fill(0,0,width,height,V4UiTheme.color(MapUiPalette.Role.BACKGROUND));}
    /** Parent and child share the color buffer, not depth ordering. Flush before
     * clearing depth so a parent's text (z=300+) cannot pierce a nested modal. */
    protected final void modalBackdrop(GuiGraphics g,Screen parent,float partial){
        if(parent.width==width&&parent.height==height)parent.render(g,-10000,-10000,partial);
        else g.fill(0,0,width,height,V5MapChrome.color(MapUiPalette.Role.BACKGROUND));
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT,net.minecraft.client.Minecraft.ON_OSX);
        g.fill(0,0,width,height,0x99111920);g.flush();
    }
    // Screen.render also renders its vanilla background (including blur). Our backdrop
    // has already been drawn; a second background would obscure custom editor labels.
    protected void renderUi(GuiGraphics g,int mx,int my,float partial){for(var widget:renderables)widget.render(g,mx,my,partial);}
    /** Vanilla tooltip positioning uses unscaled window coordinates; keep the
     * bounds and glyphs here in our logical UI space instead. */
    protected final void tooltip(GuiGraphics g,Component content,int mx,int my){
        int width=com.wanstu.cartograph.v4.MapTooltipLayout.textWidth(ui.width());
        int limit=com.wanstu.cartograph.v4.MapTooltipLayout.maxLines(ui.height());
        if(width<8||limit<1)return;
        var wrapped=font.split(content,width);
        var lines=new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
        lines.addAll(wrapped.subList(0,Math.min(limit,wrapped.size())));
        if(wrapped.size()>limit)lines.set(lines.size()-1,Component.literal("…").getVisualOrderText());
        if(lines.isEmpty())return;
        int textWidth=0;for(var line:lines)textWidth=Math.max(textWidth,font.width(line));
        var r=com.wanstu.cartograph.v4.MapTooltipLayout.place(ui.width(),ui.height(),mx,my,textWidth,lines.size());
        var c=V5MapChrome.current();
        g.flush();g.pose().pushPose();
        try{
            g.pose().translate(0,0,100);
            V5MapChrome.surface(g,r,c);
            int y=r.y()+5;
            for(var line:lines){g.drawString(font,line,r.x()+5,y,c.ink(),false);y+=11;}
            g.flush();
        }finally{g.pose().popPose();}
    }
    @Override public final void render(GuiGraphics g,int mx,int my,float partial){
        backdrop(g,partial);g.flush();g.pose().pushPose();
        try{
            g.pose().translate(0,0,300);
            g.pose().scale((float)ui.scale(),(float)ui.scale(),1);
            renderUi(g,(int)Math.floor(ui.logical(mx)),(int)Math.floor(ui.logical(my)),partial);g.flush();
        }finally{g.pose().popPose();}
    }
    @Override public final boolean mouseClicked(double x,double y,int b){return clickUi(ui.logical(x),ui.logical(y),b);}
    @Override public final boolean mouseDragged(double x,double y,int b,double dx,double dy){return dragUi(ui.logical(x),ui.logical(y),b,ui.logical(dx),ui.logical(dy));}
    @Override public final boolean mouseReleased(double x,double y,int b){return releaseUi(ui.logical(x),ui.logical(y),b);}
    @Override public final boolean mouseScrolled(double x,double y,double horizontal,double vertical){return scrollUi(ui.logical(x),ui.logical(y),horizontal,vertical);}
    @Override public void mouseMoved(double x,double y){super.mouseMoved(ui.logical(x),ui.logical(y));}
    protected boolean clickUi(double x,double y,int b){return super.mouseClicked(x,y,b);}
    protected boolean dragUi(double x,double y,int b,double dx,double dy){return super.mouseDragged(x,y,b,dx,dy);}
    protected boolean releaseUi(double x,double y,int b){return super.mouseReleased(x,y,b);}
    protected boolean scrollUi(double x,double y,double h,double v){return super.mouseScrolled(x,y,h,v);}
}
