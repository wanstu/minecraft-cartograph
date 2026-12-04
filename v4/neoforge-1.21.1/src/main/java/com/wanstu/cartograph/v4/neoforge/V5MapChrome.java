package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapHudLayout.Rect;
import com.wanstu.cartograph.v4.MapUiPalette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** V5 floating chrome. Exact prototype theme tokens, independent of terrain colors. */
final class V5MapChrome {
    record Colors(int paper,int ink,int muted,int accent,int soft,int line){}
    private V5MapChrome(){}
    static Colors colors(MapUiPalette.Theme theme){
        return switch(theme){
            case FOREST->new Colors(0xfff8f7f2,0xff24352c,0xff687569,0xff40694c,0xffdfe9d9,0xffd5dbd0);
            case SLATE->new Colors(0xff222e36,0xffeaf1f2,0xffaebfc3,0xff74b4c4,0xff334b52,0xff43565d);
            case EARTH->new Colors(0xfff8edda,0xff4c3b2a,0xff927c64,0xff956b3e,0xffecdbbb,0xffd9c7a9);
        };
    }
    static void surface(GuiGraphics g,Rect r,Colors c){
        if(r.w()<1||r.h()<1)return;
        rounded(g,r.x(),r.y(),r.w(),r.h(),c.line());
        if(r.w()>2&&r.h()>2)rounded(g,r.x()+1,r.y()+1,r.w()-2,r.h()-2,c.paper());
    }
    static void inset(GuiGraphics g,Rect r,int color){
        if(r.w()>4&&r.h()>4)rounded(g,r.x()+2,r.y()+2,r.w()-4,r.h()-4,color);
    }
    private static void rounded(GuiGraphics g,int x,int y,int w,int h,int c){
        int radius=Math.min(4,Math.min(w,h)/2);
        if(radius<2){g.fill(x,y,x+w,y+h,c);return;}
        if(w>2*radius)g.fill(x+radius,y,x+w-radius,y+h,c);
        if(w>2&&h>2)g.fill(x+1,y+1,x+w-1,y+h-1,c);
        if(h>2*radius)g.fill(x,y+radius,x+w,y+h-radius,c);
    }
    static void text(GuiGraphics g,Font font,String text,int x,int y,int width,int color){
        if(width>0&&!text.isEmpty())g.drawString(font,font.plainSubstrByWidth(text,width),x,y,color,false);
    }
}
