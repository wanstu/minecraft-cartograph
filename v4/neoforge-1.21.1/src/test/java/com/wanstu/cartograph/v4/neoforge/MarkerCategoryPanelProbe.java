package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.Category;
/** Actual layer popover input callbacks; no Minecraft instance or world required. */
public final class MarkerCategoryPanelProbe {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static void click(V4LayerPanel p,double x,double y,int w,int h){
        check(p.click(x,y,0,w,h),"category click consumed");check(p.release(),"category release consumed");
    }
    static int[] origin(V4LayerPanel p,int w,int h){
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(p.contains(x,y,w,h))return new int[]{x,y};
        throw new AssertionError("panel absent");
    }
    public static void main(String[] args){
        var layers=new MapLayers();var panel=new V4LayerPanel(layers);panel.toggle(MapHudLayout.floating(new MapDisplaySettings.Ui(1,640,600),false,true));
        var at=origin(panel,640,600);
        int x=at[0]+10,y=at[1]+24;
        int structureMask=layers.categoryMask();
        click(panel,x,y+20*((MapLayers.Layer.values().length+StructureCatalog.Category.values().length+2)+Category.TRANSPORT.ordinal())+10,640,600);
        check(!layers.markerCategoryVisible(Category.TRANSPORT)&&layers.markerCategoryVisible(Category.RESOURCE),"independent category toggle");
        click(panel,x,y+20*((MapLayers.Layer.values().length+StructureCatalog.Category.values().length+2)+Category.values().length+1)+10,640,600);
        check(layers.markerCategoryMask()==0&&layers.categoryMask()==structureMask,"none does not change structure");
        click(panel,x,y+20*((MapLayers.Layer.values().length+StructureCatalog.Category.values().length+2)+Category.values().length)+10,640,600);
        check(layers.markerCategoryMask()==MarkerStore.ALL_CATEGORIES,"all");
        at=origin(panel,320,180);x=at[0]+10;y=at[1]+24;
        check(!panel.scroll(-1,-1,-1,320,180),"outside scroll ignored");
        for(int i=0;i<30;i++)check(panel.scroll(x,y+10,-1,320,180),"small-screen scroll");
        int rows=Math.min((MapLayers.Layer.values().length+StructureCatalog.Category.values().length+2)+Category.values().length+2,(180-24-8)/20);
        click(panel,x,y+20*(rows-1)+10,320,180);
        check(layers.markerCategoryMask()==0,"last row reachable on small screen");
        click(panel,x,y+20*(rows-2)+10,320,180);
        check(layers.markerCategoryMask()==MarkerStore.ALL_CATEGORIES,"all reachable on small screen");
        var custom=MarkerStore.CustomCategory.create("港口",0x55b7d8);
        var snapshot=new MarkerStore.Snapshot(1,java.util.List.of(),java.util.List.of(),java.util.List.of(custom));
        var customLayers=new MapLayers();var customPanel=new V4LayerPanel(customLayers,()->snapshot);
        customPanel.toggle(MapHudLayout.floating(new MapDisplaySettings.Ui(1,640,600),false,true));
        at=origin(customPanel,640,600);x=at[0]+10;y=at[1]+24;
        int customRow=MapLayers.Layer.values().length+StructureCatalog.Category.values().length+2+Category.values().length;
        click(customPanel,x,y+20*customRow+10,640,600);
        check(!customLayers.markerCategoryVisible(custom.id()),"custom category toggle");
        click(customPanel,x,y+20*(customRow+2)+10,640,600);
        check(!customLayers.markerCategoryVisible(custom.id())&&customLayers.markerCategoryMask()==0,"none hides built-in and custom");
        click(customPanel,x,y+20*(customRow+1)+10,640,600);
        check(customLayers.markerCategoryVisible(custom.id())&&customLayers.markerCategoryMask()==MarkerStore.ALL_CATEGORIES,"all restores custom");
        System.out.println("PASS: actual category layer input, all/none, small-screen scrolling, independent structure mask");
    }
}
