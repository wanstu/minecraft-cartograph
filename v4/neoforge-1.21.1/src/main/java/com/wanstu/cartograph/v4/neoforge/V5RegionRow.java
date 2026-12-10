package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapHudLayout.Rect;
import com.wanstu.cartograph.v4.MapUiPalette;
import com.wanstu.cartograph.v4.NamedRegion;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Native clickable row showing authored color, name, area and boundary kind. */
final class V5RegionRow extends Button {
    private final NamedRegion region;
    V5RegionRow(int x,int y,int w,int h,NamedRegion region,OnPress press){
        super(x,y,w,h,Component.literal(region.name()),press,DEFAULT_NARRATION);
        this.region=region;
    }
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        V5MapChrome.button(g,new Rect(x,y,w,h),active,isHoveredOrFocused());
        var font=V5Fonts.ui();
        int available=Math.max(0,w-31),textX=x+26;
        String name=font.plainSubstrByWidth(region.name(),available);
        var shape=Component.translatable(region.polygon()==null?"cartograph_v4.manager.region_rectangle":"cartograph_v4.manager.region_polygon");
        String meta=font.plainSubstrByWidth(Component.translatable("cartograph_v4.manager.region_row",shape,region.area()).getString(),available);
        g.fill(x+5,y+5,x+21,y+h-5,0xff000000|region.color());
        g.renderOutline(x+5,y+5,16,h-10,V5MapChrome.color(MapUiPalette.Role.BORDER));
        g.drawString(font,name,textX,y+3,V5MapChrome.color(active?MapUiPalette.Role.TEXT:MapUiPalette.Role.DISABLED),false);
        g.drawString(font,meta,textX,y+14,V5MapChrome.color(MapUiPalette.Role.MUTED),false);
    }
}
