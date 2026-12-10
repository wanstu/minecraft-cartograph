package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MarkerStore;
import com.wanstu.cartograph.v4.MarkerStore.*;
import com.wanstu.cartograph.v4.MapUiPalette;
import com.wanstu.cartograph.v4.MapManagerPage;
import com.wanstu.cartograph.v4.MapManagerLayout;
import com.wanstu.cartograph.v4.MapDisplaySettings;
import com.wanstu.cartograph.v4.MarkerListQuery;
import net.minecraft.client.gui.components.EditBox;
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
    private String query="";
    private MarkerListQuery.Sort sort=MarkerListQuery.Sort.STORED;
    private EditBox search;
    private boolean searchDirty;
    private double sortX,sortZ;
    private MapManagerPage pagination=MapManagerPage.of(0,1,0);
    private final Map<Button,Component> details=new LinkedHashMap<>();
    private String filterId;
    private long seen=-1;
    private boolean waiting;
    private UUID purgeConfirmation;
    V4MarkerManager(V4MapScreen parent,V4MapSession session){
        super(parent,Component.translatable("cartograph_v4.manager.markers_title"));this.parent=parent;this.session=session;
    }
    @Override protected MapDisplaySettings.Ui layoutUi(MapDisplaySettings settings){return managerUi(settings);}
    @Override protected void initUi(){
        var layout=MapManagerLayout.of(MapManagerLayout.Kind.MARKERS,ui.height());
        int left=ui.width()/2-145,rows=layout.rows();
        List<Marker> list=visibleList();
        details.clear();pagination=MapManagerPage.of(page,rows,list.size());page=pagination.page();
        addRenderableWidget(V4UiButton.at(Component.translatable(trash?"cartograph_v4.manager.trash":"cartograph_v4.manager.active"),b->{trash=!trash;page=0;purgeConfirmation=null;rebuildWidgets();},left,29,100,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.reload"),b->session.markers.reload(),left+105,29,90,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.back"),b->onClose(),left+200,29,90,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.category_filter",filterId==null?Component.translatable("cartograph_v4.manager.all_categories"):categoryLabel(filterId)),b->{
            if(waiting||session.markers.busy())return;
            minecraft.setScreen(new V5CategoryPicker(this,session,filterId,true,null,value->{filterId=value;page=0;purgeConfirmation=null;}));
        },left,53,208,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.categories.manage"),b->{if(!waiting&&!session.markers.busy())minecraft.setScreen(new V5MarkerCategoryManager(this,session));},left+212,53,78,20));
        search=addRenderableWidget(new V5TextField(font,left,77,208,20,Component.translatable("cartograph_v4.manager.marker_search")));
        search.setMaxLength(120);search.setValue(query);search.setHint(Component.translatable("cartograph_v4.manager.marker_search"));
        search.setResponder(value->{query=value;page=0;purgeConfirmation=null;searchDirty=true;});
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.marker_sort."+sort.name().toLowerCase(Locale.ROOT)),b->{
            sort=MarkerListQuery.Sort.values()[(sort.ordinal()+1)%MarkerListQuery.Sort.values().length];
            if(minecraft.player!=null){sortX=minecraft.player.getX();sortZ=minecraft.player.getZ();}
            page=0;purgeConfirmation=null;rebuildWidgets();
        },left+212,77,78,20));
        for(int i=pagination.from();i<pagination.to();i++){
            Marker m=list.get(i);int y=layout.rowY(i-pagination.from());
            var full=Component.literal("["+categoryLabel(m.categoryId()).getString()+"] "+m.name()+" ("+m.x()+", "+m.y()+", "+m.z()+")");
            var entry=addRenderableWidget(new V5MarkerRow(left,y,trash?126:190,layout.rowHeight(),m,categoryLabel(m.categoryId()),session.icons,b->{
                if(waiting||trash||session.markers.busy())return;
                var editor=new V4MarkerEditor(parent,session,m,m.x(),m.y(),m.z(),false);
                editor.returnTo(this);minecraft.setScreen(editor);
            }));
            details.put(entry,full);
            if(trash){
                addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.restore"),b->{
                    purgeConfirmation=null;
                    if(!waiting&&session.markers.change(new Change(Action.RESTORE,m.id(),null)))waiting=true;
                },left+130,y+3,78,20));
                addRenderableWidget(V4UiButton.at(Component.translatable(m.id().equals(purgeConfirmation)?"cartograph_v4.manager.confirm":"cartograph_v4.manager.purge"),b->{
                    if(waiting||session.markers.busy())return;
                    if(!m.id().equals(purgeConfirmation)){purgeConfirmation=m.id();rebuildWidgets();return;}
                    if(session.markers.change(new Change(Action.PURGE,m.id(),null))){waiting=true;purgeConfirmation=null;rebuildWidgets();}
                },left+212,y+3,78,20));
            }
            else addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.center"),b->{parent.centerOn(m);minecraft.setScreen(parent);},left+194,y+3,96,20));
        }
        var previous=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.previous"),b->{if(page>0){page--;purgeConfirmation=null;rebuildWidgets();}},left,ui.height()-48,100,20));
        var next=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.next"),b->{if(pagination.next()){page++;purgeConfirmation=null;rebuildWidgets();}},left+190,ui.height()-48,100,20));
        previous.active=pagination.previous();next.active=pagination.next();
        seen=session.markers.completed;
    }
    private List<String> categoryIds(){
        var ids=new ArrayList<String>();for(Category c:Category.values())ids.add(MarkerStore.builtinId(c));
        if(session.markers.snapshot!=null)for(var c:session.markers.snapshot.categories())ids.add(c.id());
        return ids;
    }
    private Component categoryLabel(String id){
        if(MarkerStore.isBuiltinId(id))return Component.translatable("cartograph_v4.marker.category."+id.substring(8).toLowerCase(Locale.ROOT));
        if(session.markers.snapshot!=null)for(var c:session.markers.snapshot.categories())if(c.id().equals(id))return Component.literal(c.name());
        return Component.translatable("cartograph_v4.marker.category.general");
    }
    void refreshCategories(){
        if(filterId!=null&&!categoryIds().contains(filterId))filterId=null;
        page=0;rebuildWidgets();
    }
    private List<Marker> visibleList(){
        var s=session.markers.snapshot;
        if(s==null)return List.of();
        var list=trash?s.trash():s.active();
        return MarkerListQuery.filter(list,filterId,query,sort,sortX,sortZ);
    }
    @Override public void tick(){
        boolean changed=seen!=session.markers.completed;
        if(changed){waiting=false;if(filterId!=null&&!categoryIds().contains(filterId))filterId=null;}
        if(searchDirty){
            int cursor=search.getCursorPosition();searchDirty=false;rebuildWidgets();
            setFocused(search);search.setFocused(true);search.setCursorPosition(Math.min(cursor,query.length()));
        }else if(changed)rebuildWidgets();
    }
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
        V5MapChrome.surface(g,new com.wanstu.cartograph.v4.MapHudLayout.Rect(left,4,panelWidth,Math.max(1,ui.height()-9)),V5MapChrome.current());
        V5MapChrome.heading(g,font,title.getString(),left+12,9,panelWidth-24,V5MapChrome.current().ink());
        super.renderUi(g,mx,my,partial);
        session.icons.flush(g);
        V5MapChrome.centeredText(g,font,Component.translatable("cartograph_v4.manager.page_total",page+1,pagination.pages()).getString(),ui.width()/2,ui.height()-42,V5MapChrome.color(MapUiPalette.Role.TEXT));
        String msg=session.markers.busy()?Component.translatable("cartograph_v4.manager.busy").getString():session.markers.error!=null?session.markers.error:purgeConfirmation!=null?Component.translatable("cartograph_v4.manager.purge_marker").getString():session.markers.snapshot!=null&&pagination.total()==0?Component.translatable(!query.isBlank()?"cartograph_v4.manager.marker_no_matches":trash?"cartograph_v4.manager.empty_trash":"cartograph_v4.manager.empty").getString():"";
        V5MapChrome.centeredText(g,font,font.plainSubstrByWidth(msg,Math.max(1,ui.width()-12)),ui.width()/2,ui.height()-19,V5MapChrome.color(session.markers.error!=null||purgeConfirmation!=null?MapUiPalette.Role.ERROR:MapUiPalette.Role.MUTED));
        for(var entry:details.entrySet())if(entry.getKey().isMouseOver(mx,my)){
            tooltip(g,entry.getValue(),mx,my);
            break;
        }
    }
}
