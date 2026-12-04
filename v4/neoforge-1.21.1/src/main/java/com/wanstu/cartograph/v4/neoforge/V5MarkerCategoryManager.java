package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.*;

/** User-defined category CRUD. Deletion always migrates markers before removing the category. */
final class V5MarkerCategoryManager extends V4ScaledScreen {
    private static final int[] COLORS={0xffcc55,0x72b9e8,0x76c78a,0xec7373,0xc1a1ed,0xe9a15a,0x55c8ba,0xd98eb2,0xa5b5c8,0xd7d3a1};
    private final V4MarkerManager parent;
    private final V4MapSession session;
    private EditBox name;
    private String draftName="";
    private String editingId,targetId=MarkerStore.builtinId(Category.GENERAL);
    private int color=COLORS[0],page,rows=4;
    private String error;
    private boolean waiting;
    private long receipt;
    private String deleteConfirmation;
    private MapManagerPage pagination=MapManagerPage.of(0,4,0);
    V5MarkerCategoryManager(V4MarkerManager parent,V4MapSession session){
        super(()->session.display,Component.translatable("cartograph_v4.categories.title"));
        this.parent=parent;this.session=session;
    }
    private List<CustomCategory> categories(){return session.markers.snapshot==null?List.of():session.markers.snapshot.categories();}
    private List<String> targets(){
        var out=new ArrayList<String>();for(Category c:Category.values())out.add(MarkerStore.builtinId(c));
        for(var c:categories())if(!c.id().equals(editingId))out.add(c.id());
        return out;
    }
    private Component targetLabel(){
        if(MarkerStore.isBuiltinId(targetId)){
            try{return Component.translatable("cartograph_v4.marker.category."+Category.valueOf(targetId.substring(8)).name().toLowerCase(Locale.ROOT));}catch(RuntimeException ignored){}
        }
        for(var c:categories())if(c.id().equals(targetId))return Component.literal(c.name());
        return Component.translatable("cartograph_v4.marker.category.general");
    }
    private void submit(CategoryChange change){
        if(waiting||session.markers.busy())return;
        receipt=session.markers.completed;
        if(session.markers.changeCategory(change)){waiting=true;error=null;}
        else error=Component.translatable("cartograph_v4.manager.unavailable").getString();
    }
    private void save(){
        if(waiting)return;
        try{
            if(editingId==null)submit(CategoryChange.create(CustomCategory.create(draftName,color)));
            else submit(CategoryChange.rename(new CustomCategory(editingId,draftName,color)));
        }catch(IllegalArgumentException ex){error=Component.translatable("cartograph_v4.categories.invalid").getString();}
    }
    private void edit(CustomCategory category){
        editingId=category.id();draftName=category.name();color=category.color();deleteConfirmation=null;error=null;rebuildWidgets();
    }
    private void delete(CustomCategory category){
        if(waiting)return;
        if(!category.id().equals(deleteConfirmation)){deleteConfirmation=category.id();rebuildWidgets();return;}
        if(category.id().equals(targetId)){error=Component.translatable("cartograph_v4.categories.choose_target").getString();return;}
        submit(CategoryChange.delete(category.id(),targetId));
        if(waiting){deleteConfirmation=null;editingId=null;}
    }
    @Override protected void initUi(){
        int panel=Math.max(1,Math.min(316,ui.width()-8)),left=(ui.width()-panel)/2,inner=Math.max(1,panel-16);
        rows=Math.max(1,Math.min(6,(ui.height()-176)/28));
        pagination=MapManagerPage.of(page,rows,categories().size());page=pagination.page();
        name=addRenderableWidget(new EditBox(font,left+8,34,Math.max(1,inner-80),20,Component.translatable("cartograph_v4.categories.name")));
        name.setMaxLength(32);name.setValue(draftName);name.setResponder(value->draftName=value);
        addRenderableWidget(V4UiButton.at(Component.literal(String.format("#%06X",color)),b->minecraft.setScreen(new V5ColorPicker(this,()->session.display,color,value->color=value)),left+panel-68,34,60,20));
        addRenderableWidget(V4UiButton.at(Component.translatable(editingId==null?"cartograph_v4.categories.add":"cartograph_v4.categories.rename_save"),b->save(),left+8,58,inner,20));
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.categories.migrate_to",targetLabel()),b->{
            var options=targets();if(options.isEmpty())return;int at=options.indexOf(targetId);targetId=options.get((at+1)%options.size());b.setMessage(Component.translatable("cartograph_v4.categories.migrate_to",targetLabel()));
        },left+8,82,inner,20));
        int top=106;
        for(int i=pagination.from();i<pagination.to();i++){
            CustomCategory c=categories().get(i);int y=top+(i-page*rows)*28;
            addRenderableWidget(V4UiButton.at(Component.literal(c.name()),b->edit(c),left+8,y,Math.max(1,inner-126),22));
            addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.categories.edit"),b->edit(c),left+inner-114,y,52,22));
            addRenderableWidget(V4UiButton.at(Component.translatable(c.id().equals(deleteConfirmation)?"cartograph_v4.manager.confirm":"cartograph_v4.manager.purge"),b->delete(c),left+inner-58,y,58,22));
        }
        int footer=ui.height()-48;
        var previous=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.previous"),b->{if(page>0){page--;deleteConfirmation=null;rebuildWidgets();}},left+8,footer,90,20));
        var next=addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.next"),b->{if(pagination.next()){page++;deleteConfirmation=null;rebuildWidgets();}},left+inner-98,footer,90,20));
        previous.active=pagination.previous();next.active=pagination.next();
        addRenderableWidget(V4UiButton.at(Component.translatable("cartograph_v4.manager.back"),b->onClose(),left+panel/2-42,ui.height()-24,84,18));
    }
    private static int nextColor(int value){for(int i=0;i<COLORS.length;i++)if(COLORS[i]==value)return COLORS[(i+1)%COLORS.length];return COLORS[0];}
    @Override public void tick(){
        if(waiting&&session.markers.completed!=receipt){
            waiting=false;
            if(session.markers.success){editingId=null;draftName="";page=0;error=null;deleteConfirmation=null;}
            else error=session.markers.error;
            rebuildWidgets();
        }
    }
    @Override public void onClose(){if(!waiting){parent.refreshCategories();minecraft.setScreen(parent);}}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected boolean scrollUi(double mx,double my,double h,double v){
        if(!waiting&&v!=0){int target=page+(v>0?-1:1);if(target>=0&&target<pagination.pages()){page=target;deleteConfirmation=null;rebuildWidgets();}}
        return true;
    }
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        int panel=Math.max(1,Math.min(316,ui.width()-8)),left=(ui.width()-panel)/2;
        V5MapChrome.surface(g,new MapHudLayout.Rect(left,4,panel,Math.max(1,ui.height()-8)),V5MapChrome.current());
        super.renderUi(g,mx,my,partial);
        int y=112;
        for(int i=pagination.from();i<pagination.to();i++){
            var c=categories().get(i);int rowY=y+(i-page*rows)*28;
            g.fill(left+9,rowY+7,left+19,rowY+17,0xff000000|c.color());
            g.renderOutline(left+9,rowY+7,10,10,V5MapChrome.color(MapUiPalette.Role.BORDER));
        }
        V5MapChrome.text(g,font,title.getString(),left+8,12,panel-16,V5MapChrome.current().ink());
        if(ui.height()>=220){
            String builtins=Component.translatable("cartograph_v4.categories.builtins_note").getString();
            g.drawString(font,font.plainSubstrByWidth(builtins,panel-16),left+8,ui.height()-68,V5MapChrome.color(MapUiPalette.Role.MUTED),false);
        }
        String status=waiting?Component.translatable("cartograph_v4.manager.busy").getString():error!=null?error:deleteConfirmation!=null?Component.translatable("cartograph_v4.categories.delete_confirm").getString():Component.translatable("cartograph_v4.manager.page_total",page+1,pagination.pages()).getString();
        g.drawCenteredString(font,font.plainSubstrByWidth(status,panel-16),ui.width()/2,ui.height()-54,V5MapChrome.color(error!=null||deleteConfirmation!=null?MapUiPalette.Role.ERROR:MapUiPalette.Role.MUTED));
    }
}
