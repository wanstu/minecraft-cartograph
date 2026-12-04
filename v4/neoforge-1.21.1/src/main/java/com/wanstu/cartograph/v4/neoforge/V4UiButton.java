package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.MapUiPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Native Button input, focus, narration and sound; shared Cartograph chrome. */
final class V4UiButton extends Button {
    V4UiButton(int x,int y,int w,int h,Component text,OnPress press){
        super(x,y,w,h,text,press,DEFAULT_NARRATION);
    }
    static V4UiButton at(Component text,OnPress press,int x,int y,int w,int h){return new V4UiButton(x,y,Math.max(1,w),h,text,press);}
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        g.fill(x,y,x+w,y+h,!active?V4UiTheme.color(MapUiPalette.Role.PANEL):isHoveredOrFocused()?V4UiTheme.color(MapUiPalette.Role.HOVER):V4UiTheme.color(MapUiPalette.Role.CONTROL));
        g.renderOutline(x,y,w,h,active&&isHoveredOrFocused()?V4UiTheme.color(MapUiPalette.Role.ACCENT):V4UiTheme.color(MapUiPalette.Role.BORDER));
        var font=Minecraft.getInstance().font;
        g.drawCenteredString(font,font.plainSubstrByWidth(getMessage().getString(),Math.max(0,w-8)),x+w/2,y+(h-8)/2,active?V4UiTheme.color(MapUiPalette.Role.TEXT):V4UiTheme.color(MapUiPalette.Role.DISABLED));
    }
}
