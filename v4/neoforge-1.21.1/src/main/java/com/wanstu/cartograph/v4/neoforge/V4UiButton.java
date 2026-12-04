package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.MapUiPalette;
import com.wanstu.cartograph.v4.MapHudLayout.Rect;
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
        V5MapChrome.button(g,new Rect(x,y,w,h),active,isHoveredOrFocused());
        var font=Minecraft.getInstance().font;
        String label=font.plainSubstrByWidth(getMessage().getString(),Math.max(0,w-8));
        g.drawString(font,label,x+(w-font.width(label))/2,y+(h-8)/2,V5MapChrome.color(active?MapUiPalette.Role.TEXT:MapUiPalette.Role.DISABLED),false);
    }
}
