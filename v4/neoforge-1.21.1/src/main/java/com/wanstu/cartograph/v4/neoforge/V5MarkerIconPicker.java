package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.Icon;
import com.wanstu.cartograph.v4.MarkerIconCatalog.Group;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.Consumer;

/** Shared picker for world and book markers; only confirmation changes the editor draft. */
final class V5MarkerIconPicker extends V4ScaledScreen {
    private final V4AnnotationPanel parent;
    private final V4MapSession session;
    private final Consumer<Icon> apply;
    private final int color;
    private final String markerName;
    private Icon selected;
    private Group group;
    private String query="";
    private int page,columns,left,top,panelWidth,cellWidth;
    private final List<Button> cells=new ArrayList<>();
    private List<Icon> matches=List.of();
    private Button previous,next,groupButton;
    private EditBox search;
    V5MarkerIconPicker(V4AnnotationPanel parent,V4MapSession session,Icon selected,int color,String markerName,Consumer<Icon> apply){
        super(()->session.display,Component.translatable("cartograph_v4.icons.title"));
        this.parent=parent;this.session=session;this.selected=selected;this.color=color;this.markerName=markerName;this.apply=apply;
    }
    private static Component tr(String key,Object... args){return Component.translatable("cartograph_v4.icons."+key,args);}
    private static String iconName(Icon icon){return V4AnnotationPanel.label("icon."+icon.name().toLowerCase(Locale.ROOT)).getString();}
    private static String groupName(Group group){return tr("group."+group.name().toLowerCase(Locale.ROOT)).getString();}
    private Component groupLabel(){return group==null?tr("all"):Component.literal(groupName(group));}
    @Override protected void initUi(){
        panelWidth=Math.max(1,Math.min(316,ui.width()-8));left=(ui.width()-panelWidth)/2;
        int inner=Math.max(1,panelWidth-12),x=left+6;
        search=addRenderableWidget(new V5TextField(font,x,27,inner,20,tr("search")));
        search.setMaxLength(80);search.setHint(tr("search"));search.setValue(query);
        groupButton=addRenderableWidget(V4UiButton.at(groupLabel(),b->{
            group=group==null?Group.values()[0]:group.ordinal()+1<Group.values().length?Group.values()[group.ordinal()+1]:null;
            b.setMessage(groupLabel());page=0;refresh();
        },x,51,inner,20));
        columns=Math.max(1,Math.min(6,inner/45));cellWidth=inner/columns;
        top=91;int rows=Math.max(1,Math.min(6,(ui.height()-top-44)/34));
        cells.clear();
        for(int i=0;i<columns*rows;i++){
            final int slot=i;
            cells.add(addRenderableWidget(V4UiButton.at(Component.empty(),b->{
                int index=page*cells.size()+slot;
                if(index<matches.size()){selected=matches.get(index);refresh();}
            },x+(i%columns)*cellWidth,top+(i/columns)*34,Math.max(1,cellWidth-2),32)));
        }
        int footer=ui.height()-42,half=Math.max(1,(inner-4)/2);
        previous=addRenderableWidget(V4UiButton.at(Component.literal("‹"),b->{page--;refresh();},x,footer,34,18));
        next=addRenderableWidget(V4UiButton.at(Component.literal("›"),b->{page++;refresh();},x+inner-34,footer,34,18));
        addRenderableWidget(V4UiButton.at(tr("choose"),b->{apply.accept(selected);onClose();},x,footer+20,half,20));
        addRenderableWidget(V4UiButton.at(V4AnnotationPanel.label("cancel"),b->onClose(),x+half+4,footer+20,half,20));
        search.setResponder(value->{query=value;page=0;refresh();});refresh();
    }
    private void refresh(){
        matches=MarkerIconCatalog.find(group,query,V5MarkerIconPicker::iconName,V5MarkerIconPicker::groupName);
        int count=cells.size(),pages=Math.max(1,(matches.size()+count-1)/count);page=Math.max(0,Math.min(page,pages-1));
        for(int i=0;i<count;i++){var b=cells.get(i);int idx=page*count+i;b.visible=b.active=idx<matches.size();}
        previous.active=page>0;next.active=page+1<pages;
    }
    @Override protected boolean scrollUi(double mx,double my,double h,double v){if(v!=0){page+=v>0?-1:1;refresh();}return true;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        var c=V5MapChrome.current();
        V5MapChrome.surface(g,new MapHudLayout.Rect(left,4,panelWidth,ui.height()-8),c);
        V5MapChrome.text(g,font,title.getString(),left+8,12,panelWidth-16,c.ink());
        super.renderUi(g,mx,my,partial);
        session.icons.draw(MapIcons.marker(selected),left+17,82,17,0xff000000|color);
        V5MapChrome.text(g,font,tr("preview",markerName.isBlank()?iconName(selected):markerName+" · "+iconName(selected)).getString(),left+30,78,panelWidth-38,c.ink());
        for(int i=0;i<cells.size();i++){
            var b=cells.get(i);if(!b.visible)continue;
            Icon icon=matches.get(page*cells.size()+i);
            if(icon==selected)V5MapChrome.button(g,new MapHudLayout.Rect(b.getX(),b.getY(),b.getWidth(),b.getHeight()),true,true);
            int cx=b.getX()+b.getWidth()/2;
            session.icons.draw(MapIcons.marker(icon),cx,b.getY()+11,16,icon==selected?0xff000000|color:c.ink());
            String label=font.plainSubstrByWidth(iconName(icon),Math.max(1,b.getWidth()-4));
            g.drawString(font,label,cx-font.width(label)/2,b.getY()+22,c.ink(),false);
        }
        if(matches.isEmpty())V5MapChrome.text(g,font,tr("empty").getString(),left+8,top+6,panelWidth-16,c.muted());
        String pages=(page+1)+" / "+Math.max(1,(matches.size()+cells.size()-1)/cells.size())+" · "+matches.size();
        g.drawString(font,pages,(ui.width()-font.width(pages))/2,ui.height()-37,c.muted(),false);
        session.icons.flush(g);
    }
}
