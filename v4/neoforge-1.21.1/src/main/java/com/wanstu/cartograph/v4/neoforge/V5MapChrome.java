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
    static Colors current(){return colors(V4UiTheme.current());}
    static int color(MapUiPalette.Role role){
        var c=current();
        return switch(role){
            case BACKGROUND,PANEL,CONTROL->c.paper();
            case HEADER,HOVER,SELECTED->c.soft();
            case BORDER,TRACK->c.line();
            case ACCENT,COLOR->c.accent();
            case TEXT->c.ink();
            case MUTED,DISABLED->c.muted();
            case ERROR->V4UiTheme.current()==MapUiPalette.Theme.SLATE?0xffffb4ac:0xff9d342d;
            default->V4UiTheme.color(role);
        };
    }
    static void button(GuiGraphics g,Rect r,boolean enabled,boolean highlighted){
        var c=current();
        rounded(g,r.x(),r.y(),r.w(),r.h(),enabled&&highlighted?c.accent():c.line());
        if(r.w()>2&&r.h()>2)rounded(g,r.x()+1,r.y()+1,r.w()-2,r.h()-2,enabled&&highlighted?c.soft():c.paper());
    }
    static void popup(GuiGraphics g,Font font,Rect r,int header,String title,int mx,int my){
        var c=current();
        surface(g,r,c);
        if(r.h()<header||r.w()<30||header<12)return;
        int right=r.x()+r.w();
        g.fill(r.x()+5,r.y()+header-1,right-5,r.y()+header,c.line());
        text(g,font,title,r.x()+8,r.y()+(header-8)/2,r.w()-36,c.ink());
        var close=new Rect(Math.max(r.x(),right-24),r.y()+2,Math.min(22,r.w()),header-4);
        if(close.contains(mx,my))inset(g,close,c.soft());
        text(g,font,"×",right-15,r.y()+(header-8)/2,10,c.accent());
    }
    static void row(GuiGraphics g,Rect r,boolean selected,boolean hovered){
        if(selected||hovered)inset(g,r,current().soft());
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
    /** Larger heading, snapped to an integral physical font scale where possible. */
    static void heading(GuiGraphics g,Font font,String text,int x,int y,int width,int color){
        double physical=net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale()*Math.hypot(g.pose().last().pose().m00(),g.pose().last().pose().m01());
        double snapped=Math.max(1,Math.round(1.3*physical))/physical;
        float scale=(float)(snapped>=1.15&&snapped<=1.5?snapped:1.3);
        if(width<=0)return;
        String clipped=font.plainSubstrByWidth(text,Math.max(1,(int)Math.floor(width/scale)));
        g.pose().pushPose();
        try{g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);g.drawString(font,clipped,0,0,color,false);}finally{g.pose().popPose();}
    }
    static void centeredText(GuiGraphics g,Font font,String text,int x,int y,int color){
        g.drawString(font,text,x-font.width(text)/2,y,color,false);
    }
    static void text(GuiGraphics g,Font font,String text,int x,int y,int width,int color){
        if(width>0&&!text.isEmpty())g.drawString(font,font.plainSubstrByWidth(text,width),x,y,color,false);
    }
}
