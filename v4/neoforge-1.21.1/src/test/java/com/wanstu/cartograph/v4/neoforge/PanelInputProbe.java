package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
public final class PanelInputProbe {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        int cases=0,subpixelFailures=0;
        for(int[] dims:new int[][]{{450,270},{640,360},{1280,720},{320,180}})for(double scale:new double[]{1,1.25,1.5,2,3,4}){
            var settings=new MapDisplaySettings();settings.ui(scale);
            var u=MapDisplaySettings.Ui.of(settings,dims[0],dims[1]);
            int w=u.width(),h=u.height();var hud=MapHudLayout.floating(u,false,true);
            var layers=new V4LayerPanel(new MapLayers());layers.toggle(hud);
            var view=new V4ViewPanel();view.toggle(hud);
            var display=new V4DisplayPanel(settings);display.toggle(hud);
            // All ordinary panels leave an outside point unconsumed and capture an inside press.
            check(!layers.click(-1,-1,0,w,h)&&!layers.scroll(-1,-1,1,w,h)&&!layers.drag(4,0,w,h),"layer outside");
            check(!view.click(-1,-1,0,w,h,false,c->{})&&!view.scroll(-1,-1,1,w,h)&&!view.drag(4,0,w,h),"view outside");
            check(!display.click(-1,-1,0,w,h)&&!display.drag(4,0,w,h),"display outside");
            // Scan actual bounds, using the panel's hit test (not guessed coordinates).
            int lx=-1,ly=-1,vx=-1,vy=-1,dx=-1,dy=-1;
            outer:for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(layers.contains(x,y,w,h)){lx=x;ly=y;break outer;}
            outer:for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(view.contains(x,y,w,h)){vx=x;vy=y;break outer;}
            outer:for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(display.contains(x,y,w,h)){dx=x;dy=y;break outer;}
            check(lx>=0&&vx>=0&&dx>=0,"panel bounds");
            check(layers.click(lx+5,ly+5,0,w,h)&&layers.drag(8,0,w,h)&&layers.release(),"layer capture");
            check(view.click(vx+5,vy+5,0,w,h,false,c->{})&&view.drag(8,0,w,h)&&view.release(),"view capture");
            check(display.click(dx+5,dy+5,0,w,h)&&display.drag(8,0,w,h)&&display.release(),"display capture");
            check(!layers.drag(4,0,w,h)&&!view.drag(4,0,w,h)&&!display.drag(4,0,w,h),"release");
            check(layers.isOpen()&&view.isOpen()&&display.isOpen(),"popover stays open");
            // Simulate repeated fractional GUI mouse deltas, which occur with UI scaling.
            if(w>260){
                int left=-1,top=-1;
                outer:for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(layers.contains(x,y,w,h)){left=x;top=y;break outer;}
                layers.click(left+5,top+5,0,w,h);
                int direction=left+192+6<=w?1:-1;
                for(int i=0;i<20;i++)layers.drag(.25*direction,0,w,h);
                layers.release();
                int moved=-1;
                for(int x=0;x<w;x++)if(layers.contains(x,top,w,h)){moved=x;break;}
                if(moved==left)subpixelFailures++;
            }
            cases++;
        }
        System.out.println("PASS: "+cases+" panel input/layout scale combinations; layer fractional drag failures="+subpixelFailures);
        if(subpixelFailures>0)throw new AssertionError("Layer panel drops fractional mouse deltas");
    }
}
