package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapHudLayout.Rect;
import com.wanstu.cartograph.v4.MapIcons;
import com.wanstu.cartograph.v4.MapUiPalette;
import com.wanstu.cartograph.v4.MarkerStore.Marker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Native clickable row; label, category and actual authored symbol are visible without hover. */
final class V5MarkerRow extends Button {
    private final Marker marker;
    private final Component category;
    private final V4IconAtlas icons;
    V5MarkerRow(int x,int y,int w,int h,Marker marker,Component category,V4IconAtlas icons,OnPress press){
        super(x,y,w,h,Component.literal(marker.name()),press,DEFAULT_NARRATION);
        this.marker=marker;this.category=category;this.icons=icons;
    }
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        V5MapChrome.button(g,new Rect(x,y,w,h),active,isHoveredOrFocused());
        var font=V5Fonts.ui();
        int available=Math.max(0,w-31),textX=x+26;
        String name=font.plainSubstrByWidth(marker.name(),available);
        String meta=font.plainSubstrByWidth(category.getString(),available);
        g.drawString(font,name,textX,y+3,V5MapChrome.color(active?MapUiPalette.Role.TEXT:MapUiPalette.Role.DISABLED),false);
        g.drawString(font,meta,textX,y+14,V5MapChrome.color(MapUiPalette.Role.MUTED),false);
        icons.annotation(MapIcons.marker(marker.icon()),x+13,y+h/2,18,0xff000000|marker.color(),0xff303d43,false);
    }
}
