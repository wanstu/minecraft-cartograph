package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapHudLayout.Rect;
import com.wanstu.cartograph.v4.MapUiPalette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Native text editing with the same V5 chrome as annotation editors. */
final class V5TextField extends EditBox {
    V5TextField(Font font,int x,int y,int width,int height,Component message){
        super(font,x+4,y+Math.max(0,(height-8)/2),Math.max(1,width-8),8,message);
        setBordered(false);setTextShadow(false);
    }
    private Rect bounds(){return new Rect(getX()-4,getY()-6,getWidth()+8,getHeight()+12);}
    @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial){
        V5MapChrome.button(g,bounds(),active,isFocused()||isMouseOver(mx,my));
        setTextColor(V5MapChrome.color(MapUiPalette.Role.TEXT));
        setTextColorUneditable(V5MapChrome.color(MapUiPalette.Role.DISABLED));
        super.renderWidget(g,mx,my,partial);
    }
    @Override public boolean isMouseOver(double x,double y){return visible&&bounds().contains(x,y);}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0&&active&&isMouseOver(x,y)){
            return super.mouseClicked(Math.max(getX(),Math.min(getX()+getWidth()-.01,x)),getY()+1,button);
        }
        return super.mouseClicked(x,y,button);
    }
}