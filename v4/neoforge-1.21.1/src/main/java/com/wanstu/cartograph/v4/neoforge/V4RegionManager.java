package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

final class V4RegionManager extends V4ScaledScreen{
    private final V4MapScreen parent;
    private final V4RegionState state;
    private int page;
    private String query="";
    private RegionListQuery.Sort sort=RegionListQuery.Sort.STORED;
    private EditBox search;
    private boolean searchDirty;
    private int searchCursor;
    private MapManagerPage pagination=MapManagerPage.of(0,1,0);
    private final Map<Button,Component> details=new LinkedHashMap<>();
    private boolean trash,waiting;
    private long seen=-1;
    private UUID purge;
    V4RegionManager(V4MapScreen parent,V4RegionState state){super(parent,Component.translatable("cartograph_v4.manager.regions_title"));this.parent=parent;this.state=state;}
    @Override protected void initUi(){
        int w=Math.min(300,ui.width()-16),left=(ui.width()-w)/2,bw=(w-6)/4,rows=Math.max(1,Math.min(8,(ui.height()-110)/24));
        var snapshot=state.snapshot;
        List<NamedRegion> list=RegionListQuery.filter(snapshot==null?List.of():trash?snapshot.trash():snapshot.active(),query,sort);
        details.clear();pagination=MapManagerPage.of(page,rows,list.size());page=pagination.page();
        addRenderableWidget(V4UiButton.at(Component.translatable(trash?"cartograph_v4.manager.trash":"cartograph_v4.manager.active"),b->{trash=!trash;page=0;purge=null;rebuildWidgets();},left,10,bw,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.new"),b->{if(!state.busy()&&state.snapshot!=null){parent.beginRegion();minecraft.setScreen(parent);}},left+bw+2,10,bw,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.reload"),b->state.reload(),left+2*(bw+2),10,bw,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.back"),b->onClose(),left+3*(bw+2),10,bw,20));
        search=addRenderableWidget(new V5TextField(font,left,34,Math.max(1,3*bw+4),20,Component.translatable("cartograph_v4.manager.region_search")));
        search.setMaxLength(120);search.setValue(query);search.setHint(Component.translatable("cartograph_v4.manager.region_search"));
        search.setResponder(value->{query=value;searchCursor=search.getCursorPosition();page=0;purge=null;searchDirty=true;});
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.region_sort."+sort.name().toLowerCase(Locale.ROOT)),b->{sort=RegionListQuery.Sort.values()[(sort.ordinal()+1)%RegionListQuery.Sort.values().length];page=0;purge=null;rebuildWidgets();},left+3*(bw+2),34,bw,20));
        for(int i=pagination.from();i<pagination.to();i++){
            var r=list.get(i);int y=58+(i-page*rows)*24;
            var entry=addRenderableWidget(V4UiButton.at(Component.literal(r.name()),b->{if(!trash&&!state.busy())minecraft.setScreen(new V4RegionEditor(parent,state,r,r.minX(),r.minZ(),r.maxX(),r.maxZ()));},left,y,2*bw,20));
            details.put(entry,Component.translatable("cartograph_v4.manager.region_details",r.name(),r.area(),r.polygon()==null?4:r.polygon().points().size(),r.minX(),r.minZ(),r.maxX(),r.maxZ()).append(r.description().isBlank()?Component.empty():Component.literal("\n"+r.description())));
            if(trash){
                addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.restore"),b->{purge=null;if(state.change(new NamedRegionStore.Change(Action.RESTORE,r.id(),null)))waiting=true;},left+2*(bw+2),y,bw,20));
                addRenderableWidget(V4UiButton.at(Component.translatable(r.id().equals(purge)?"cartograph_v4.manager.confirm":"cartograph_v4.manager.purge"),b->{
                    if(state.busy())return;if(!r.id().equals(purge)){purge=r.id();rebuildWidgets();return;}
                    if(state.change(new NamedRegionStore.Change(Action.PURGE,r.id(),null))){waiting=true;purge=null;rebuildWidgets();}
                },left+3*(bw+2),y,bw,20));
            }else addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.center"),b->{parent.centerRegion(r);minecraft.setScreen(parent);},left+2*(bw+2),y,2*bw,20));
        }
        var previous=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.previous"),b->{if(page>0){page--;purge=null;rebuildWidgets();}},left,ui.height()-46,bw,20));
        var next=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.next"),b->{if(pagination.next()){page++;purge=null;rebuildWidgets();}},left+3*(bw+2),ui.height()-46,bw,20));
        previous.active=pagination.previous();next.active=pagination.next();
        seen=state.completed;
    }
    @Override public void tick(){
        if(seen!=state.completed){waiting=false;rebuildWidgets();}
        if(searchDirty){searchCursor=search.getCursorPosition();searchDirty=false;rebuildWidgets();setFocused(search);search.setFocused(true);search.setCursorPosition(Math.min(searchCursor,query.length()));}
    }
    @Override protected boolean scrollUi(double mx,double my,double h,double v){
        if(!waiting&&v!=0){
            int target=page+(v>0?-1:1);
            if(target>=0&&target<pagination.pages()){
                page=target;purge=null;rebuildWidgets();
            }
        }
        return true;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(!waiting)minecraft.setScreen(parent);}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        int panelWidth=Math.max(1,Math.min(316,ui.width()-8)),left=(ui.width()-panelWidth)/2;
        V5MapChrome.surface(g,new com.wanstu.cartograph.v4.MapHudLayout.Rect(left,4,panelWidth,Math.max(1,ui.height()-9)),V5MapChrome.current());
        super.renderUi(g,mx,my,partial);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.manager.page_total",page+1,pagination.pages()).getString(),ui.width()/2,ui.height()-40,V5MapChrome.color(MapUiPalette.Role.TEXT));
        String msg=state.busy()?Component.translatable("cartograph_v4.manager.busy").getString():state.error!=null?state.error:purge!=null?Component.translatable("cartograph_v4.manager.purge_region").getString():state.snapshot!=null&&pagination.total()==0?Component.translatable(!query.isBlank()?"cartograph_v4.manager.region_no_matches":trash?"cartograph_v4.manager.empty_trash":"cartograph_v4.manager.empty").getString():Component.translatable("cartograph_v4.manager.region_hint").getString();
        g.drawCenteredString(font,font.plainSubstrByWidth(msg,Math.max(1,ui.width()-10)),ui.width()/2,ui.height()-18,V5MapChrome.color(state.error!=null||purge!=null?MapUiPalette.Role.ERROR:MapUiPalette.Role.MUTED));
        for(var entry:details.entrySet())if(entry.getKey().isMouseOver(mx,my)){
            var lines=font.split(entry.getValue(),Math.max(24,Math.min(220,ui.width()-24)));
            g.renderTooltip(font,lines,mx,my);
            break;
        }
    }
}
