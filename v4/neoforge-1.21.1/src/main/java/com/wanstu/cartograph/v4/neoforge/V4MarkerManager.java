package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MarkerStore.*;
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
        int last=Math.max(0,(list.size()-1)/rows);page=Math.min(page,last);
        addRenderableWidget(Button.builder(Component.translatable(trash?"cartograph_v4.manager.trash":"cartograph_v4.manager.active"),b->{trash=!trash;page=0;purgeConfirmation=null;rebuildWidgets();}).bounds(left,13,100,20).build());
        addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.reload"),b->session.markers.reload()).bounds(left+105,13,90,20).build());
        addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.back"),b->onClose()).bounds(left+200,13,90,20).build());
        addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.category_filter",filter==null?Component.translatable("cartograph_v4.manager.all_categories"):categoryLabel(filter)),b->{
            filter=filter==null?Category.values()[0]:filter.ordinal()+1<Category.values().length?Category.values()[filter.ordinal()+1]:null;
            page=0;purgeConfirmation=null;rebuildWidgets();
        }).bounds(left,37,290,20).build());
        for(int i=page*rows;i<Math.min(list.size(),(page+1)*rows);i++){
            Marker m=list.get(i);int y=top+(i-page*rows)*24;
            String label=font.plainSubstrByWidth("["+categoryLabel(m.category()).getString()+"] "+m.name()+" ("+m.x()+", "+m.y()+", "+m.z()+")",trash?116:180);
            addRenderableWidget(Button.builder(Component.literal(label),b->{
                if(waiting||trash)return;
                minecraft.setScreen(new V4MarkerEditor(parent,session,m,m.x(),m.y(),m.z(),false));
            }).bounds(left,y,trash?126:190,20).build());
            if(trash){
                addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.restore"),b->{
                    purgeConfirmation=null;
                    if(!waiting&&session.markers.change(new Change(Action.RESTORE,m.id(),null)))waiting=true;
                }).bounds(left+130,y,78,20).build());
                addRenderableWidget(Button.builder(Component.translatable(m.id().equals(purgeConfirmation)?"cartograph_v4.manager.confirm":"cartograph_v4.manager.purge"),b->{
                    if(waiting||session.markers.busy())return;
                    if(!m.id().equals(purgeConfirmation)){purgeConfirmation=m.id();rebuildWidgets();return;}
                    if(session.markers.change(new Change(Action.PURGE,m.id(),null))){waiting=true;purgeConfirmation=null;rebuildWidgets();}
                }).bounds(left+212,y,78,20).build());
            }
            else addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.center"),b->{parent.centerOn(m);minecraft.setScreen(parent);}).bounds(left+194,y,96,20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.previous"),b->{if(page>0){page--;purgeConfirmation=null;rebuildWidgets();}}).bounds(left,ui.height()-48,100,20).build());
        addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.manager.next"),b->{if(page<last){page++;purgeConfirmation=null;rebuildWidgets();}}).bounds(left+190,ui.height()-48,100,20).build());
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
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(!waiting)minecraft.setScreen(parent);}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        super.renderUi(g,mx,my,partial);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.manager.page",page+1).getString(),ui.width()/2,ui.height()-42,0xffd3dce0);
        String msg=session.markers.busy()?Component.translatable("cartograph_v4.manager.busy").getString():session.markers.error!=null?session.markers.error:purgeConfirmation!=null?Component.translatable("cartograph_v4.manager.purge_marker").getString():session.markers.snapshot!=null&&visibleList().isEmpty()?Component.translatable(trash?"cartograph_v4.manager.empty_trash":"cartograph_v4.manager.empty").getString():"";
        g.drawCenteredString(font,font.plainSubstrByWidth(msg,Math.max(1,ui.width()-12)),ui.width()/2,ui.height()-19,0xffe2b2a8);
    }
}
