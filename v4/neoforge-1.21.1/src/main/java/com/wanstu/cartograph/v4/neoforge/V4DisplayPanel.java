package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Compact display settings, in the same logical coordinate space as the map toolbar. */
final class V4DisplayPanel {
    private final MapDisplaySettings state;
    private final Runnable openQuality;
    private boolean open,dragging,captured,positioned;
    private double x=34,y=38;
    private int first;
    private boolean themeError;
    private static final int HEADER=22,ROW=24,COUNT=10;
    V4DisplayPanel(MapDisplaySettings state){this(state,()->{});}
    V4DisplayPanel(MapDisplaySettings state,Runnable openQuality){this.state=state;this.openQuality=openQuality;}
    boolean isOpen(){return open;}
    void toggle(MapHudLayout hud){
        if(open){close();return;}
        open=true;
        if(!positioned)for(var c:hud.controls())if(c.action()==MapHudLayout.Action.SETTINGS){x=c.bounds().x()+c.bounds().w()+4;y=c.bounds().y();positioned=true;break;}
    }
    void close(){open=false;dragging=false;}
    private MapHudLayout.Rect layout(int width,int height){
        int w=Math.min(220,width),h=Math.min(HEADER+COUNT*ROW,height);
        x=Math.max(0,Math.min(x,width-w));y=Math.max(0,Math.min(y,height-h));
        first=Math.max(0,Math.min(first,COUNT-visibleRows(h)));
        return new MapHudLayout.Rect((int)Math.round(x),(int)Math.round(y),w,h);
    }
    private static int visibleRows(int h){return Math.max(0,Math.min(COUNT,(h-HEADER)/ROW));}
    private static String tr(String k,Object... args){return Component.translatable("cartograph_v4.display."+k,args).getString();}
    private static String factor(double v){return String.format(Locale.ROOT,"%.2f×",v);}
    void render(GuiGraphics g,Font font,int width,int height,int mx,int my,double effective){
        if(!open)return;
        var r=layout(width,height);
        V5MapChrome.popup(g,font,r,HEADER,tr("title"),mx,my);
        if(r.h()<HEADER||r.w()<120)return;
        String[] names={tr("ui"),tr("labels"),tr("markers"),tr("follow"),tr("theme"),tr("annotation"),tr("animation"),tr("camera_animation"),tr("quality"),tr("reset")};
        String[] values={factor(state.ui()),factor(state.labels()),factor(state.markers()),tr(state.followZoom()?"on":"off"),tr("theme."+V4UiTheme.current().name().toLowerCase(Locale.ROOT)),tr("annotation."+state.annotationMode().name().toLowerCase(Locale.ROOT)),tr(state.annotationAnimations()?"on":"off"),tr(state.cameraAnimations()?"on":"off"),Component.translatable("cartograph_v4.quality."+state.quality().selected().name().toLowerCase(Locale.ROOT)).getString(),""};
        for(int slot=0;slot<visibleRows(r.h());slot++){
            int i=first+slot;
            int top=r.y()+HEADER+slot*ROW,right=r.x()+r.w();
            V5MapChrome.row(g,new MapHudLayout.Rect(r.x(),top,r.w(),ROW),false,mx>=r.x()&&mx<right&&my>=top&&my<top+ROW);
            int labelWidth=Math.max(1,r.w()-(i<3?112:65));
            g.drawString(font,font.plainSubstrByWidth(names[i],labelWidth),r.x()+6,top+4,V5MapChrome.color(MapUiPalette.Role.TEXT),false);
            if(i<3){
                V5MapChrome.centeredText(g,font,values[i],right-54,top+4,V5MapChrome.color(MapUiPalette.Role.ACCENT));
                V5MapChrome.centeredText(g,font,"−",right-98,top+4,V5MapChrome.color(MapUiPalette.Role.TEXT));
                V5MapChrome.centeredText(g,font,"+",right-11,top+4,V5MapChrome.color(MapUiPalette.Role.TEXT));
                if(i==0&&effective<state.ui())g.drawString(font,tr("fit",factor(effective)),r.x()+6,top+14,V5MapChrome.color(MapUiPalette.Role.MUTED),false);
            }else if(i>=3&&i<=8)V5MapChrome.centeredText(g,font,font.plainSubstrByWidth(i==4&&themeError?tr("theme_failed"):values[i],Math.max(1,65)),right-36,top+6,V5MapChrome.color(i==4&&themeError?MapUiPalette.Role.ERROR:MapUiPalette.Role.ACCENT));
        }
    }
    boolean contains(double mx,double my,int width,int height){return open&&layout(width,height).contains(mx,my);}
    boolean click(double mx,double my,int button,int width,int height){
        if(!open)return false;
        var r=layout(width,height);
        if(!r.contains(mx,my))return false;
        if(button!=0)return true;
        captured=true;
        if(my<r.y()+HEADER){if(mx>=r.x()+r.w()-24)close();else dragging=true;return true;}
        if(r.w()<120)return true;
        int slot=(int)((my-r.y()-HEADER)/ROW),right=r.x()+r.w();
        if(slot>=visibleRows(r.h()))return true;
        int row=first+slot;
        if(row<3){
            double step=mx>=right-23?.25:mx>=right-110&&mx<right-86?-.25:0;
            if(step!=0)switch(row){case 0->state.ui(state.ui()+step);case 1->state.labels(state.labels()+step);case 2->state.markers(state.markers()+step);}
        }else if(row==3)state.followZoom(!state.followZoom());
        else if(row==4)themeError=!V4UiTheme.cycle();
        else if(row==5){var modes=MapAnnotationMotion.Mode.values();state.annotationMode(modes[(state.annotationMode().ordinal()+1)%modes.length]);}
        else if(row==6)state.annotationAnimations(!state.annotationAnimations());
        else if(row==7)state.cameraAnimations(!state.cameraAnimations());
        else if(row==8){close();openQuality.run();}
        else if(row==9)state.reset();
        return true;
    }
    boolean scroll(double mx,double my,double vertical,int width,int height){
        if(!contains(mx,my,width,height))return false;
        if(vertical!=0){first+=vertical>0?-1:1;layout(width,height);}
        return true;
    }
    boolean drag(double dx,double dy,int width,int height){
        if(!captured)return false;
        if(open&&dragging){x+=dx;y+=dy;layout(width,height);}
        return true;
    }
    boolean release(){boolean consumed=captured;captured=false;dragging=false;return consumed;}
}
