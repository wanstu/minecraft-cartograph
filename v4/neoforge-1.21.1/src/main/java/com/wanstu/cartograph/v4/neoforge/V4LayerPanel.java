package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapLayers;
import com.wanstu.cartograph.v4.MarkerStore;
import com.wanstu.cartograph.v4.MapLayers.Layer;
import com.wanstu.cartograph.v4.StructureCatalog;
import com.wanstu.cartograph.v4.MapUiPalette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Modal map-local layer popover; input is consumed before map interaction. */
final class V4LayerPanel {
    private static final int ROW=20,HEADER=24;
    private static final Layer[] LAYERS=Layer.values();
    private static final StructureCatalog.Category[] CATEGORIES=StructureCatalog.Category.values();
    private static final MarkerStore.Category[] MARKER_CATEGORIES=MarkerStore.Category.values();
    private static final int STRUCTURE_START=LAYERS.length,STRUCTURE_ACTIONS=STRUCTURE_START+CATEGORIES.length,STRUCTURE_END=STRUCTURE_ACTIONS+2;
    private static final int COUNT=STRUCTURE_END+MARKER_CATEGORIES.length+2;
    private final MapLayers state;
    private boolean open,dragging,captured,positioned;
    private double positionX=34,positionY=38;
    private int x,y,w,h,scroll,rows;
    V4LayerPanel(MapLayers state){this.state=state;}
    private static String tr(String key){return Component.translatable("cartograph_v4.layers."+key).getString();}
    private void layout(int width,int height){
        w=Math.min(192,Math.max(1,width-8));
        rows=Math.max(0,Math.min(COUNT,(height-HEADER-8)/ROW));
        h=HEADER+rows*ROW;
        positionX=Math.max(0,Math.min(positionX,width-w));positionY=Math.max(0,Math.min(positionY,height-h));
        x=(int)Math.round(positionX);y=(int)Math.round(positionY);
        scroll=Math.max(0,Math.min(scroll,COUNT-rows));
    }
    void toggle(com.wanstu.cartograph.v4.MapHudLayout hud){
        open=!open;dragging=false;
        if(open&&!positioned)for(var c:hud.controls())if(c.action()==com.wanstu.cartograph.v4.MapHudLayout.Action.LAYERS){
            positionX=c.bounds().x()+c.bounds().w()+6;positionY=c.bounds().y();positioned=true;break;
        }
    }
    boolean isOpen(){return open;}
    void close(){open=false;dragging=false;}
    void render(GuiGraphics g,Font font,int width,int height,int mx,int my){
        if(!open)return;
        layout(width,height);
        g.fill(x,y,x+w,y+h,V4UiTheme.color(MapUiPalette.Role.PANEL));
        g.renderOutline(x,y,w,h,V4UiTheme.color(MapUiPalette.Role.BORDER));
        g.fill(x+1,y+1,x+w-1,y+HEADER,V4UiTheme.color(MapUiPalette.Role.HEADER));
        g.drawString(font,font.plainSubstrByWidth(tr("title"),Math.max(1,w-30)),x+7,y+8,V4UiTheme.color(MapUiPalette.Role.TEXT));
        g.drawCenteredString(font,"×",x+w-13,y+8,V4UiTheme.color(MapUiPalette.Role.TEXT));
        for(int i=0;i<rows;i++){
            int row=scroll+i,top=y+HEADER+i*ROW;
            boolean hovered=mx>=x&&mx<x+w&&my>=top&&my<top+ROW;
            if(hovered)g.fill(x+1,top,x+w-1,top+ROW,V4UiTheme.color(MapUiPalette.Role.HOVER));
            String label;boolean selected;
            if(row<STRUCTURE_START){label=tr(LAYERS[row].name().toLowerCase(java.util.Locale.ROOT));selected=state.visible(LAYERS[row]);}
            else if(row<STRUCTURE_ACTIONS){var category=CATEGORIES[row-STRUCTURE_START];label=tr("category."+category.name().toLowerCase(java.util.Locale.ROOT));selected=state.categoryVisible(category);}
            else if(row<STRUCTURE_END){label=tr(row==STRUCTURE_ACTIONS?"all":"none");selected=false;}
            else if(row<COUNT-2){
                var category=MARKER_CATEGORIES[row-STRUCTURE_END];
                label=Component.translatable("cartograph_v4.layers.marker_category",Component.translatable("cartograph_v4.marker.category."+category.name().toLowerCase(java.util.Locale.ROOT))).getString();selected=state.markerCategoryVisible(category);
            }else{label=tr(row==COUNT-2?"markers_all":"markers_none");selected=false;}
            int left=x+((row>=STRUCTURE_START&&row<STRUCTURE_ACTIONS||row>=STRUCTURE_END&&row<COUNT-2)?16:7);
            if(row<STRUCTURE_ACTIONS||row>=STRUCTURE_END&&row<COUNT-2){
                g.renderOutline(left,top+5,10,10,V4UiTheme.color(MapUiPalette.Role.BORDER));
                if(selected)g.fill(left+2,top+7,left+8,top+13,V4UiTheme.color(MapUiPalette.Role.ACCENT));
                left+=15;
            }
            g.drawString(font,font.plainSubstrByWidth(label,Math.max(1,x+w-left-8)),left,top+6,V4UiTheme.color(MapUiPalette.Role.TEXT));
        }
        if(rows>0&&rows<COUNT){
            int top=y+HEADER,track=rows*ROW,thumb=Math.max(5,track*rows/COUNT);
            int pos=top+(track-thumb)*scroll/(COUNT-rows);
            g.fill(x+w-4,pos,x+w-1,pos+thumb,V4UiTheme.color(MapUiPalette.Role.ACCENT));
        }
    }
    boolean contains(double mx,double my,int width,int height){
        if(!open)return false;layout(width,height);return mx>=x&&mx<x+w&&my>=y&&my<y+h;
    }
    boolean click(double mx,double my,int button,int width,int height){
        if(!open)return false;

        layout(width,height);
        if(mx<x||mx>=x+w||my<y||my>=y+h)return false;
        if(button!=0)return true;
        captured=true;
        if(my<y+HEADER){
            if(mx>=x+w-25)close();else dragging=true;
            return true;
        }
        int row=scroll+(int)(my-y-HEADER)/ROW;
        if(row<STRUCTURE_START)state.toggle(LAYERS[row]);
        else if(row<STRUCTURE_ACTIONS)state.toggleCategory(CATEGORIES[row-STRUCTURE_START]);
        else if(row<STRUCTURE_END)state.setAllCategories(row==STRUCTURE_ACTIONS);
        else if(row<COUNT-2)state.toggleMarkerCategory(MARKER_CATEGORIES[row-STRUCTURE_END]);
        else if(row<COUNT)state.setAllMarkerCategories(row==COUNT-2);
        return true;
    }
    boolean drag(double dx,double dy,int width,int height){
        if(!captured)return false;
        if(open&&dragging){positionX+=dx;positionY+=dy;layout(width,height);}
        return true;
    }
    boolean release(){boolean consumed=captured;captured=false;dragging=false;return consumed;}
    boolean scroll(double mx,double my,double vertical,int width,int height){
        if(!contains(mx,my,width,height))return false;
        layout(width,height);
        if(vertical!=0)scroll=Math.max(0,Math.min(COUNT-rows,scroll+(vertical>0?-1:1)));
        return true;
    }
}
