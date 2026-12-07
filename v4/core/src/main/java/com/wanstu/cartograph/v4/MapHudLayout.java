package com.wanstu.cartograph.v4;

import java.util.*;

/** One immutable layout for drawing, hit tests and overlay exclusion in GUI pixels. */
public final class MapHudLayout {
    public enum Action { LAYERS, VIEW, MARKERS, REGIONS, SETTINGS, DIAGNOSTICS, ZOOM_IN, ZOOM_OUT, CENTER, NORTH, CLOSE, TELEPORT }
    public record Rect(int x,int y,int w,int h){
        public boolean contains(double px,double py){return px>=x&&py>=y&&px<x+w&&py<y+h;}
        public boolean intersects(Rect other){return x<other.x+other.w&&x+w>other.x&&y<other.y+other.h&&y+h>other.y;}
    }
    public record Control(Action action,Rect bounds){}
    public record Dock(Rect bounds,List<Control> controls){
        public Dock{controls=List.copyOf(controls);}
    }
    private final Rect header,status,debug;
    private final List<Control> controls;
    private final List<Dock> docks;
    private final int width,height;
    private final double scale;
    public MapHudLayout(int width,int height,boolean diagnostics){
        this(width,height,diagnostics,1);
    }
    private MapHudLayout(int width,int height,boolean diagnostics,double scale){
        if(width<1||height<1)throw new IllegalArgumentException("Viewport");
        this.width=width;this.height=height;this.scale=scale;
        header=new Rect(0,0,width,Math.min(32,height));
        status=new Rect(0,Math.max(0,height-18),width,Math.min(height,18));
        List<Control> buttons=new ArrayList<>();
        List<Dock> groups=new ArrayList<>();
        // Six tools fit into two meaningful groups. Compact screens retain
        // every action while reducing button size rather than hiding controls.
        int gap=2,pad=2,split=6;
        int available=Math.max(0,height-header.h-status.h-12);
        int size=Math.min(28,Math.min(Math.max(0,(width-28)/3),Math.max(0,(available-2*2*pad-4*gap-split)/6)));
        if(size>=10){
            int left=6,top=header.h+6,right=width-6-size-2*pad;
            Action[] editing={Action.LAYERS,Action.VIEW,Action.MARKERS,Action.REGIONS};
            Action[] settings={Action.SETTINGS,Action.DIAGNOSTICS};
            Action[] zoom={Action.ZOOM_IN,Action.ZOOM_OUT};
            Action[] navigation={Action.CENTER,Action.NORTH};
            Dock tools=dock(left,top,size,pad,gap,editing);
            groups.add(tools);
            groups.add(dock(left,tools.bounds.y+tools.bounds.h+split,size,pad,gap,settings));
            int bottom=status.y-6;
            int groupHeight=2*size+gap+2*pad;
            groups.add(dock(right,bottom-2*groupHeight-split,size,pad,gap,zoom));
            groups.add(dock(right,bottom-groupHeight,size,pad,gap,navigation));
            for(var group:groups)buttons.addAll(group.controls());
        }else{
            // Extremely small windows use the earlier narrow icon-only
            // arrangement where there is enough room for reliable hit targets.
            size=Math.min(24,Math.min(Math.max(0,(width-12)/3),Math.max(0,(height-72)/6)));
            if(size>=10){
                Action[] left={Action.LAYERS,Action.VIEW,Action.MARKERS,Action.REGIONS,Action.SETTINGS,Action.DIAGNOSTICS};
                Action[] right={Action.ZOOM_IN,Action.ZOOM_OUT,Action.CENTER,Action.NORTH};
                for(int i=0;i<left.length;i++)buttons.add(new Control(left[i],new Rect(6,38+i*(size+3),size,size)));
                for(int i=0;i<right.length;i++)buttons.add(new Control(right[i],new Rect(width-6-size,height-24-(4-i)*size-(3-i)*3,size,size)));
            }
        }
        if(width>=32&&height>=26)buttons.add(new Control(Action.CLOSE,new Rect(width-26,4,22,22)));
        controls=List.copyOf(buttons);docks=List.copyOf(groups);
        int sideInset=docks.isEmpty()?40:Math.max(40,docks.get(0).bounds.w+8);
        int dw=Math.min(300,Math.max(0,width-2*sideInset)),dh=Math.min(84,Math.max(0,height-64));
        debug=diagnostics&&dw>=70&&dh>=20?new Rect((width-dw)/2,36,dw,dh):new Rect(0,0,0,0);
    }
    /** V5 floating map chrome. Legacy constructor remains a regression baseline. */
    public static MapHudLayout floating(MapDisplaySettings.Ui ui,boolean diagnostics,boolean menuOpen){
        return new MapHudLayout(ui.width(),ui.height(),diagnostics,ui.scale(),menuOpen);
    }
    private MapHudLayout(int width,int height,boolean diagnostics,double scale,boolean menuOpen){
        this.width=width;this.height=height;this.scale=scale;
        int margin=Math.min(8,Math.min(width,height)/12);
        int inner=Math.max(0,width-2*margin);
        int topH=Math.min(34,Math.max(0,(height-2*margin)/4));
        int bottomH=Math.min(42,Math.max(0,(height-2*margin)/4));
        int closeW=Math.min(26,Math.max(0,inner/3));
        int brandW=Math.min(108,Math.max(0,inner-closeW-margin));
        header=new Rect(margin,margin,brandW,topH);
        int navW=Math.min(88,Math.max(0,inner/3));
        status=new Rect(margin,height-margin-bottomH,Math.min(202,Math.max(0,inner-navW-margin)),bottomH);
        List<Control> buttons=new ArrayList<>();
        List<Dock> groups=new ArrayList<>();
        if(closeW>=12&&topH>=12)buttons.add(new Control(Action.CLOSE,new Rect(width-margin-closeW,margin,closeW,topH)));
        if(navW>=24&&bottomH>=24){
            int x=width-margin-navW,y=height-margin-bottomH;
            buttons.add(new Control(Action.VIEW,new Rect(x,y,navW,bottomH/2)));
            buttons.add(new Control(Action.CENTER,new Rect(width-margin-Math.min(26,navW),y+bottomH/2,Math.min(26,navW),bottomH-bottomH/2)));
        }
        // Menu occupies only its actual rows; use two columns when vertical space is limited.
        int free=Math.max(0,status.y-header.y-header.h-2*margin);
        Action[] actions={Action.LAYERS,Action.MARKERS,Action.REGIONS,Action.SETTINGS,
            Action.TELEPORT,Action.DIAGNOSTICS,Action.NORTH,Action.ZOOM_IN,Action.ZOOM_OUT};
        if(menuOpen&&free>=24&&inner>=48){
            int cols=free>=actions.length*16?1:2;
            int rows=(actions.length+cols-1)/cols;
            int rowH=Math.min(23,free/rows);
            int menuW=Math.min(inner,cols==1?154:252);
            int y=header.y+header.h+margin;
            List<Control> entries=new ArrayList<>();
            for(int i=0;i<actions.length;i++){
                int col=i/rows,row=i%rows,left=margin+col*menuW/cols,right=margin+(col+1)*menuW/cols;
                entries.add(new Control(actions[i],new Rect(left,y+row*rowH,right-left,rowH)));
            }
            groups.add(new Dock(new Rect(margin,y,menuW,rows*rowH),entries));
            buttons.addAll(entries);
        }
        controls=List.copyOf(buttons);docks=List.copyOf(groups);
        int dw=Math.min(280,Math.max(0,width-2*margin)),dh=Math.min(84,Math.max(0,free));
        Rect candidate=new Rect((width-dw)/2,header.y+header.h+margin,dw,dh);
        debug=diagnostics&&!menuOpen&&dw>=70&&dh>=20?candidate:new Rect(0,0,0,0);
    }
    private static Dock dock(int x,int y,int size,int pad,int gap,Action[] actions){
        List<Control> children=new ArrayList<>(actions.length);
        for(int i=0;i<actions.length;i++)children.add(new Control(actions[i],new Rect(x+pad,y+pad+i*(size+gap),size,size)));
        return new Dock(new Rect(x,y,size+2*pad,2*pad+actions.length*size+(actions.length-1)*gap),children);
    }
    public List<Dock> docks(){return docks;}
    public static MapHudLayout scaled(MapDisplaySettings.Ui ui,boolean diagnostics){return new MapHudLayout(ui.width(),ui.height(),diagnostics,ui.scale());}
    public Rect header(){return header;}
    public Rect status(){return status;}
    public Rect debug(){return debug;}
    public List<Control> controls(){return controls;}
    public Action actionAt(double x,double y){for(var c:controls)if(c.bounds.contains(x,y))return c.action;return null;}
    public boolean blocks(double x,double y){return header.contains(x,y)||status.contains(x,y)||debug.contains(x,y)||actionAt(x,y)!=null||docks.stream().anyMatch(d->d.bounds.contains(x,y));}
    public boolean permitsLabel(int x,int y,int halfWidth,int halfHeight){
        int left=(int)Math.floor((x-halfWidth)/scale),top=(int)Math.floor((y-halfHeight)/scale);
        int right=(int)Math.ceil((x+halfWidth+1)/scale),bottom=(int)Math.ceil((y+halfHeight+1)/scale);
        if(left<0||top<0||right>width||bottom>height)return false;
        var r=new Rect(left,top,right-left,bottom-top);
        if(header.intersects(r)||status.intersects(r)||(debug.w>0&&debug.intersects(r)))return false;
        for(var d:docks)if(d.bounds.intersects(r))return false;
        for(var c:controls)if(c.bounds.intersects(r))return false;
        return true;
    }
    /** A drag can only pan if its initiating press belonged to the map. */
    public static final class Gesture{
        private boolean mapDrag;
        public void press(boolean map,int button){if(button==0)mapDrag=map;}
        public boolean canPan(int button){return button==0&&mapDrag;}
        public void release(int button){if(button==0)mapDrag=false;}
        public void cancel(){mapDrag=false;}
    }
}
