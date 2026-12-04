package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapLayers;
import com.wanstu.cartograph.v4.MarkerStore;
import com.wanstu.cartograph.v4.MapLayers.Layer;
import com.wanstu.cartograph.v4.StructureCatalog;
import com.wanstu.cartograph.v4.MapUiPalette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.function.Supplier;

/** Modal map-local layer popover; input is consumed before map interaction. */
final class V4LayerPanel {
    private static final int ROW=20,HEADER=24;
    private static final Layer[] LAYERS=Layer.values();
    private static final StructureCatalog.Category[] CATEGORIES=StructureCatalog.Category.values();
    private static final MarkerStore.Category[] MARKER_CATEGORIES=MarkerStore.Category.values();
    private static final int STRUCTURE_START=LAYERS.length,STRUCTURE_ACTIONS=STRUCTURE_START+CATEGORIES.length,STRUCTURE_END=STRUCTURE_ACTIONS+2;
    private final MapLayers state;
    private final Supplier<MarkerStore.Snapshot> markerSnapshot;
    private boolean open,dragging,captured,positioned;
    private double positionX=34,positionY=38;
    private int x,y,w,h,scroll,rows;
    V4LayerPanel(MapLayers state){this(state,()->null);}
    V4LayerPanel(MapLayers state,Supplier<MarkerStore.Snapshot> markerSnapshot){this.state=state;this.markerSnapshot=markerSnapshot;}
    private List<MarkerStore.CustomCategory> customCategories(){
        var snapshot=markerSnapshot.get();return snapshot==null?List.of():snapshot.categories();
    }
    private int count(){return STRUCTURE_END+MARKER_CATEGORIES.length+customCategories().size()+2;}
    private static String tr(String key){return Component.translatable("cartograph_v4.layers."+key).getString();}
    private void layout(int width,int height){
        w=Math.min(192,Math.max(1,width-8));
        rows=Math.max(0,Math.min(count(),(height-HEADER-8)/ROW));
        h=Math.min(height,HEADER+rows*ROW);
        positionX=Math.max(0,Math.min(positionX,width-w));positionY=Math.max(0,Math.min(positionY,height-h));
        x=(int)Math.round(positionX);y=(int)Math.round(positionY);
        scroll=Math.max(0,Math.min(scroll,count()-rows));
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
        V5MapChrome.popup(g,font,new com.wanstu.cartograph.v4.MapHudLayout.Rect(x,y,w,h),HEADER,tr("title"),mx,my);
        int markerEnd=STRUCTURE_END+MARKER_CATEGORIES.length;
        var custom=customCategories();
        for(int i=0;i<rows;i++){
            int row=scroll+i,top=y+HEADER+i*ROW;
            boolean hovered=mx>=x&&mx<x+w&&my>=top&&my<top+ROW;
            V5MapChrome.row(g,new com.wanstu.cartograph.v4.MapHudLayout.Rect(x,top,w,ROW),false,hovered);
            String label;boolean selected;
            if(row<STRUCTURE_START){label=tr(LAYERS[row].name().toLowerCase(java.util.Locale.ROOT));selected=state.visible(LAYERS[row]);}
            else if(row<STRUCTURE_ACTIONS){var category=CATEGORIES[row-STRUCTURE_START];label=tr("category."+category.name().toLowerCase(java.util.Locale.ROOT));selected=state.categoryVisible(category);}
            else if(row<STRUCTURE_END){label=tr(row==STRUCTURE_ACTIONS?"all":"none");selected=false;}
            else if(row<markerEnd){
                var category=MARKER_CATEGORIES[row-STRUCTURE_END];
                label=Component.translatable("cartograph_v4.layers.marker_category",Component.translatable("cartograph_v4.marker.category."+category.name().toLowerCase(java.util.Locale.ROOT))).getString();
                selected=state.markerCategoryVisible(category);
            }else if(row<markerEnd+custom.size()){
                var category=custom.get(row-markerEnd);
                label=Component.translatable("cartograph_v4.layers.marker_category",category.name()).getString();selected=state.markerCategoryVisible(category.id());
            }else{label=tr(row==count()-2?"markers_all":"markers_none");selected=false;}
            boolean markerCategory=row>=STRUCTURE_END&&row<count()-2;
            int left=x+(row>=STRUCTURE_START&&row<STRUCTURE_ACTIONS||markerCategory?16:7);
            if(row<STRUCTURE_ACTIONS||markerCategory){
                g.renderOutline(left,top+5,10,10,V5MapChrome.color(MapUiPalette.Role.BORDER));
                if(selected)g.fill(left+2,top+7,left+8,top+13,V5MapChrome.color(MapUiPalette.Role.ACCENT));
                left+=15;
            }
            g.drawString(font,font.plainSubstrByWidth(label,Math.max(1,x+w-left-8)),left,top+6,V5MapChrome.color(MapUiPalette.Role.TEXT),false);
        }
        if(rows>0&&rows<count()){
            int top=y+HEADER,track=rows*ROW,thumb=Math.max(5,track*rows/count());
            int pos=top+(track-thumb)*scroll/(count()-rows);
            g.fill(x+w-4,pos,x+w-1,pos+thumb,V5MapChrome.color(MapUiPalette.Role.ACCENT));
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
        if(my<y+HEADER){if(mx>=x+w-25)close();else dragging=true;return true;}
        int row=scroll+(int)(my-y-HEADER)/ROW,markerEnd=STRUCTURE_END+MARKER_CATEGORIES.length;
        if(row<STRUCTURE_START)state.toggle(LAYERS[row]);
        else if(row<STRUCTURE_ACTIONS)state.toggleCategory(CATEGORIES[row-STRUCTURE_START]);
        else if(row<STRUCTURE_END)state.setAllCategories(row==STRUCTURE_ACTIONS);
        else if(row<markerEnd)state.toggleMarkerCategory(MARKER_CATEGORIES[row-STRUCTURE_END]);
        else if(row<markerEnd+customCategories().size())state.toggleMarkerCategory(customCategories().get(row-markerEnd).id());
        else if(row<count())state.setAllMarkerCategories(row==count()-2);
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
        if(vertical!=0)scroll=Math.max(0,Math.min(count()-rows,scroll+(vertical>0?-1:1)));
        return true;
    }
}
