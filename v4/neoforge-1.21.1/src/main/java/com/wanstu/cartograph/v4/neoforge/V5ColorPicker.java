package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.Locale;
import java.util.function.IntConsumer;

/** One color draft shared by HSV dragging, RGB/hex entry and palette. */
final class V5ColorPicker extends V4ScaledScreen {
    private static final int[] COLORS={0xffcc55,0xffffff,0x72b9e8,0x76c78a,0xec7373,0xc1a1ed,0xe9a15a,0x55c8ba,0xd98eb2,0xa5b5c8,0xd7d3a1,0x8e9be8,0x8cba91,0xe18a63,0x7b9caa,0xb98dce,0x56616f,0x303943,0x9a8067,0x343f33};
    private final Screen parent;
    private final IntConsumer apply;
    private int selected,dragging;
    private float hue,saturation,value;
    private EditBox hex;
    private final EditBox[] rgb=new EditBox[3];
    private Button confirm;
    private boolean valid=true,syncing;
    private MapHudLayout.Rect sv,hueBar,palette,preview,panel;
    V5ColorPicker(Screen parent,java.util.function.Supplier<MapDisplaySettings> settings,int initial,IntConsumer apply){
        super(settings,Component.translatable("cartograph_v4.color.title"));
        this.parent=parent;this.selected=initial&0xffffff;this.apply=apply;readHsv();
    }
    private static Component tr(String key){return Component.translatable("cartograph_v4.color."+key);}
    private static String format(int c){return String.format(Locale.ROOT,"#%06X",c&0xffffff);}
    private static int opaque(int c){return 0xff000000|c;}
    private static float clamp(double v){return (float)Math.max(0,Math.min(1,v));}
    private static int hsv(float h,float s,float v){return java.awt.Color.HSBtoRGB(h,s,v)&0xffffff;}
    private void readHsv(){
        var a=java.awt.Color.RGBtoHSB(selected>>16&255,selected>>8&255,selected&255,null);
        if(a[1]>0)hue=a[0];
        saturation=a[1];value=a[2];
    }
    private void setColor(int c){selected=c&0xffffff;readHsv();syncFields();}
    private void syncFields(){
        syncing=true;try{
            if(hex!=null)hex.setValue(format(selected));
            for(int i=0;i<3;i++)if(rgb[i]!=null)rgb[i].setValue(Integer.toString(selected>>(16-i*8)&255));
        }finally{syncing=false;}
        setValid(true);
    }
    private void setValid(boolean ok){valid=ok;if(confirm!=null)confirm.active=ok;}
    private void hexChanged(String input){
        if(syncing)return;
        String raw=input.strip();if(raw.startsWith("#"))raw=raw.substring(1);
        if(!raw.matches("[0-9a-fA-F]{6}")){setValid(false);return;}
        selected=Integer.parseInt(raw,16);readHsv();
        syncing=true;try{for(int i=0;i<3;i++)rgb[i].setValue(Integer.toString(selected>>(16-i*8)&255));}finally{syncing=false;}
        setValid(true);
    }
    private void rgbChanged(){
        if(syncing)return;
        int c=0;try{for(var f:rgb){int n=Integer.parseInt(f.getValue());if(n<0||n>255)throw new IllegalArgumentException();c=c<<8|n;}}
        catch(IllegalArgumentException ex){setValid(false);return;}
        selected=c;readHsv();syncing=true;try{hex.setValue(format(c));}finally{syncing=false;}setValid(true);
    }
    @Override protected void initUi(){
        dragging=0;syncing=true;
        int w=Math.min(300,ui.width()-8),h=Math.min(244,ui.height()-8),x=(ui.width()-w)/2,y=(ui.height()-h)/2;
        panel=new MapHudLayout.Rect(x,y,w,h);
        int inner=w-16,fieldY=y+h-52;
        int svH=Math.max(20,h-114);
        sv=new MapHudLayout.Rect(x+8,y+24,inner-20,svH);
        hueBar=new MapHudLayout.Rect(x+w-24,y+24,16,svH);
        palette=new MapHudLayout.Rect(x+8,y+28+svH,inner,Math.max(10,fieldY-(y+28+svH)-12));
        int unit=Math.max(20,(inner-44)/5);
        hex=addRenderableWidget(new V5TextField(font,x+8,fieldY,unit*2,18,tr("hex")));
        hex.setMaxLength(7);
        for(int i=0;i<3;i++){
            rgb[i]=addRenderableWidget(new V5TextField(font,x+8+unit*2+i*unit+3,fieldY,unit-3,18,Component.literal("RGB".substring(i,i+1))));
            rgb[i].setMaxLength(3);
        }
        preview=new MapHudLayout.Rect(x+w-42,fieldY,34,18);
        int footer=y+h-26,half=(inner-4)/2;
        confirm=addRenderableWidget(V4UiButton.at(tr("apply"),b->{if(valid){apply.accept(selected);onClose();}},x+8,footer,half,20));
        addRenderableWidget(V4UiButton.at(tr("cancel"),b->onClose(),x+12+half,footer,half,20));
        hex.setResponder(this::hexChanged);
        for(var f:rgb)f.setResponder(v->rgbChanged());
        syncing=false;syncFields();
    }
    private void choose(double mx,double my,int kind){
        if(kind==1){saturation=clamp((mx-sv.x())/Math.max(1,sv.w()-1));value=1-clamp((my-sv.y())/Math.max(1,sv.h()-1));}
        else hue=clamp((my-hueBar.y())/Math.max(1,hueBar.h()-1));
        selected=hsv(hue,saturation,value);syncFields();
    }
    @Override protected boolean clickUi(double x,double y,int b){
        if(b==0){
            if(sv.contains(x,y)||hueBar.contains(x,y)){dragging=sv.contains(x,y)?1:2;setFocused(null);choose(x,y,dragging);return true;}
            if(palette.contains(x,y)){
                int i=Math.min(COLORS.length-1,(int)((x-palette.x())*COLORS.length/palette.w()));
                setFocused(null);setColor(COLORS[i]);return true;
            }
        }
        super.clickUi(x,y,b);return true;
    }
    @Override protected boolean dragUi(double x,double y,int b,double dx,double dy){
        if(b==0&&dragging!=0){choose(x,y,dragging);return true;}
        super.dragUi(x,y,b,dx,dy);return true;
    }
    @Override protected boolean releaseUi(double x,double y,int b){if(b==0)dragging=0;super.releaseUi(x,y,b);return true;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void backdrop(GuiGraphics g,float partial){modalBackdrop(g,parent,partial);}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        var c=V5MapChrome.current();
        V5MapChrome.surface(g,panel,c);
        V5MapChrome.text(g,font,title.getString(),panel.x()+8,panel.y()+8,panel.w()-16,c.ink());
        // Horizontal saturation ramp overlaid by a vertical value gradient.
        for(int i=0;i<sv.w();i++)g.fill(sv.x()+i,sv.y(),sv.x()+i+1,sv.y()+sv.h(),opaque(hsv(hue,i/(float)Math.max(1,sv.w()-1),1)));
        g.fillGradient(sv.x(),sv.y(),sv.x()+sv.w(),sv.y()+sv.h(),0x00000000,0xff000000);
        for(int i=0;i<hueBar.h();i++)g.fill(hueBar.x(),hueBar.y()+i,hueBar.x()+hueBar.w(),hueBar.y()+i+1,opaque(hsv(i/(float)Math.max(1,hueBar.h()-1),1,1)));
        int cx=sv.x()+Math.round(saturation*(sv.w()-1)),cy=sv.y()+Math.round((1-value)*(sv.h()-1));
        g.renderOutline(cx-3,cy-3,7,7,0xff101010);g.renderOutline(cx-2,cy-2,5,5,0xffffffff);
        int hy=hueBar.y()+Math.round(hue*(hueBar.h()-1));g.renderOutline(hueBar.x()-1,hy-2,hueBar.w()+2,5,0xff101010);g.renderOutline(hueBar.x(),hy-1,hueBar.w(),3,0xffffffff);
        for(int i=0;i<COLORS.length;i++){
            int x=palette.x()+i*palette.w()/COLORS.length,right=palette.x()+(i+1)*palette.w()/COLORS.length;
            g.fill(x,palette.y(),right-1,palette.y()+palette.h(),opaque(COLORS[i]));
            if(COLORS[i]==selected)g.renderOutline(x,palette.y(),right-x,palette.h(),c.accent());
        }
        V5MapChrome.text(g,font,"HEX",hex.getX(),preview.y()-10,40,c.muted());
        for(int i=0;i<3;i++)V5MapChrome.text(g,font,"RGB".substring(i,i+1),rgb[i].getX(),preview.y()-10,12,c.muted());
        super.renderUi(g,mx,my,partial);
        g.fill(preview.x(),preview.y(),preview.x()+preview.w(),preview.y()+preview.h(),opaque(selected));
        g.renderOutline(preview.x(),preview.y(),preview.w(),preview.h(),valid?c.line():V5MapChrome.color(MapUiPalette.Role.ERROR));
    }
}
