package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MarkerStore.*;
import com.wanstu.cartograph.v4.MapUiPalette;
import com.wanstu.cartograph.v4.MapManagerPage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Paged active/trash manager; no unbounded widget creation. */
final class V4MarkerManager extends V4ScaledScreen {
    final V4MapScreen parent;
    final V4MapSession session;
    private boolean trash;
    private int page;
    private MapManagerPage pagination=MapManagerPage.of(0,1,0);
    private final Map<Button,Component> details=new LinkedHashMap<>();
    private Category filter;
    private long seen=-1;
    private boolean waiting;
    private UUID purgeConfirmation;
    V4MarkerManager(V4MapScreen parent,V4MapSession session){
        super(parent,Component.translatable("cartograph_v4.manager.markers_title"));this.parent=parent;this.session=session;
    }
    @Override protected void initUi(){
        int left=ui.width()/2-145,top=62,rows=Math.max(1,Math.min(8,(ui.height()-124)/24));
        List<Marker> list=visibleList();
        details.clear();pagination=MapManagerPage.of(page,rows,list.size());page=pagination.page();
        addRenderableWidget(V4UiButton.at(Component.translatable(trash?"cartograph_v4.manager.trash":"cartograph_v4.manager.active"),b->{trash=!trash;page=0;purgeConfirmation=null;rebuildWidgets();},left,13,100,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.reload"),b->session.markers.reload(),left+105,13,90,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.back"),b->onClose(),left+200,13,90,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.category_filter",filter==null?Component.translatable("cartograph_v4.manager.all_categories"):categoryLabel(filter)),b->{
            filter=filter==null?Category.values()[0]:filter.ordinal()+1<Category.values().length?Category.values()[filter.ordinal()+1]:null;
            page=0;purgeConfirmation=null;rebuildWidgets();
        },left,37,290,20));
        for(int i=pagination.from();i<pagination.to();i++){
            Marker m=list.get(i);int y=top+(i-page*rows)*24;
            var full=Component.literal("["+categoryLabel(m.category()).getString()+"] "+m.name()+" ("+m.x()+", "+m.y()+", "+m.z()+")");
            var entry=addRenderableWidget(V4UiButton.at(Component.literal(m.name()),b->{
                if(waiting||trash||session.markers.busy())return;
                minecraft.setScreen(new V4MarkerEditor(parent,session,m,m.x(),m.y(),m.z(),false));
            },left,y,trash?126:190,20));
            details.put(entry,full);
            if(trash){
                addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.restore"),b->{
                    purgeConfirmation=null;
                    if(!waiting&&session.markers.change(new Change(Action.RESTORE,m.id(),null)))waiting=true;
                },left+130,y,78,20));
                addRenderableWidget(V4UiButton.at(Component.translatable(m.id().equals(purgeConfirmation)?"cartograph_v4.manager.confirm":"cartograph_v4.manager.purge"),b->{
                    if(waiting||session.markers.busy())return;
                    if(!m.id().equals(purgeConfirmation)){purgeConfirmation=m.id();rebuildWidgets();return;}
                    if(session.markers.change(new Change(Action.PURGE,m.id(),null))){waiting=true;purgeConfirmation=null;rebuildWidgets();}
                },left+212,y,78,20));
            }
            else addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.center"),b->{parent.centerOn(m);minecraft.setScreen(parent);},left+194,y,96,20));
        }
        var previous=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.previous"),b->{if(page>0){page--;purgeConfirmation=null;rebuildWidgets();}},left,ui.height()-48,100,20));
        var next=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.next"),b->{if(pagination.next()){page++;purgeConfirmation=null;rebuildWidgets();}},left+190,ui.height()-48,100,20));
        previous.active=pagination.previous();next.active=pagination.next();
        if(ui.width()<306){
            int available=Math.max(1,ui.width()-8);
            for(var child:children())if(child instanceof Button button){
                int x=button.getX()-left;
                int start=4+x*available/290,end=4+(x+button.getWidth())*available/290;
                button.setX(start);button.setWidth(Math.max(1,end-start));
            }
        }
        seen=session.markers.completed;
    }
    private static Component categoryLabel(Category category){return Component.translatable("cartograph_v4.marker.category."+category.name().toLowerCase(Locale.ROOT));}
    private List<Marker> visibleList(){
        var s=session.markers.snapshot;
        if(s==null)return List.of();
        var list=trash?s.trash():s.active();
        return filter==null?list:list.stream().filter(m->m.category()==filter).toList();
    }
    @Override public void tick(){if(seen!=session.markers.completed){waiting=false;rebuildWidgets();}}
    @Override protected boolean scrollUi(double mx,double my,double h,double v){
        if(!waiting&&v!=0){
            int target=page+(v>0?-1:1);
            if(target>=0&&target<pagination.pages()){
                page=target;purgeConfirmation=null;rebuildWidgets();
            }
        }
        return true;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(!waiting)minecraft.setScreen(parent);}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        int panelWidth=Math.max(1,Math.min(316,ui.width()-8)),left=(ui.width()-panelWidth)/2;
        g.fill(left,4,left+panelWidth,ui.height()-5,V4UiTheme.color(MapUiPalette.Role.PANEL));
        g.renderOutline(left,4,panelWidth,Math.max(1,ui.height()-9),V4UiTheme.color(MapUiPalette.Role.BORDER));
        g.fill(left+1,5,left+panelWidth-1,Math.min(ui.height()-5,32),V4UiTheme.color(MapUiPalette.Role.HEADER));
        super.renderUi(g,mx,my,partial);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.manager.page_total",page+1,pagination.pages()).getString(),ui.width()/2,ui.height()-42,V4UiTheme.color(MapUiPalette.Role.TEXT));
        String msg=session.markers.busy()?Component.translatable("cartograph_v4.manager.busy").getString():session.markers.error!=null?session.markers.error:purgeConfirmation!=null?Component.translatable("cartograph_v4.manager.purge_marker").getString():session.markers.snapshot!=null&&pagination.total()==0?Component.translatable(trash?"cartograph_v4.manager.empty_trash":"cartograph_v4.manager.empty").getString():"";
        g.drawCenteredString(font,font.plainSubstrByWidth(msg,Math.max(1,ui.width()-12)),ui.width()/2,ui.height()-19,V4UiTheme.color(session.markers.error!=null||purgeConfirmation!=null?MapUiPalette.Role.ERROR:MapUiPalette.Role.MUTED));
        for(var entry:details.entrySet())if(entry.getKey().isMouseOver(mx,my)){
            var lines=font.split(entry.getValue(),Math.max(24,Math.min(220,ui.width()-24)));
            g.renderTooltip(font,lines,mx,my);
            break;
        }
    }
}
