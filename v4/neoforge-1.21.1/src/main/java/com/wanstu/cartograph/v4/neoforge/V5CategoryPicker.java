package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.Consumer;

/** Searchable direct selection shared by editors, filters and migration. */
final class V5CategoryPicker extends V4ScaledScreen {
    private record Option(String id,Component label){}
    private final Screen parent;
    private final V4MapSession session;
    private final Consumer<String> choose;
    private final String excluded,selected;
    private final boolean all;
    private final List<Button> buttons=new ArrayList<>();
    private List<Option> matches=List.of();
    private Button prev,next;
    private int page,left,panel,rows;
    private String query="";
    V5CategoryPicker(Screen parent,V4MapSession session,String selected,boolean all,String excluded,Consumer<String> choose){
        super(()->session.display,Component.translatable("cartograph_v4.categories.choose"));
        this.parent=parent;this.session=session;this.selected=selected;this.all=all;this.excluded=excluded;this.choose=choose;
    }
    static Component name(MarkerStore.Snapshot snapshot,String id){
        if(id==null)return Component.translatable("cartograph_v4.manager.all_categories");
        if(MarkerStore.isBuiltinId(id))return Component.translatable("cartograph_v4.marker.category."+id.substring(8).toLowerCase(Locale.ROOT));
        var c=snapshot==null?null:snapshot.category(id);
        return c==null?Component.translatable("cartograph_v4.marker.category.general"):Component.literal(c.name());
    }
    private List<Option> options(){
        var out=new ArrayList<Option>();
        if(all)out.add(new Option(null,name(null,null)));
        for(var c:Category.values()){String id=MarkerStore.builtinId(c);if(!Objects.equals(id,excluded))out.add(new Option(id,name(null,id)));}
        if(session.markers.snapshot!=null)for(var c:session.markers.snapshot.categories())
            if(!Objects.equals(c.id(),excluded))out.add(new Option(c.id(),Component.literal(c.name())));
        String q=query.strip().toLowerCase(Locale.ROOT);
        return out.stream().filter(o->q.isEmpty()||o.label().getString().toLowerCase(Locale.ROOT).contains(q)||
            o.id()!=null&&o.id().startsWith("builtin:")&&o.id().toLowerCase(Locale.ROOT).contains(q)).toList();
    }
    @Override protected void initUi(){
        panel=Math.min(316,Math.max(1,ui.width()-8));left=(ui.width()-panel)/2;
        int x=left+8,w=Math.max(1,panel-16),footer=ui.height()-27;
        var search=addRenderableWidget(new V5TextField(font,x,25,w,20,Component.translatable("cartograph_v4.categories.search")));
        search.setMaxLength(80);search.setValue(query);search.setHint(Component.translatable("cartograph_v4.categories.search"));
        rows=Math.max(1,Math.min(9,(footer-53)/22));buttons.clear();
        for(int i=0;i<rows;i++){final int slot=i;buttons.add(addRenderableWidget(V4UiButton.at(Component.empty(),b->{
            int at=page*rows+slot;if(at<matches.size()){choose.accept(matches.get(at).id());onClose();}
        },x,49+i*22,w,20)));}
        int third=Math.max(1,(w-8)/3);
        prev=addRenderableWidget(V4UiButton.at(Component.literal("‹"),b->{page--;refresh();},x,footer,third,20));
        addRenderableWidget(V4UiButton.at(V4AnnotationPanel.label("cancel"),b->onClose(),x+third+4,footer,third,20));
        next=addRenderableWidget(V4UiButton.at(Component.literal("›"),b->{page++;refresh();},x+2*(third+4),footer,third,20));
        search.setResponder(v->{query=v;page=0;refresh();});refresh();
    }
    private void refresh(){
        matches=options();var p=MapManagerPage.of(page,rows,matches.size());page=p.page();
        for(int i=0;i<rows;i++){var b=buttons.get(i);int at=p.from()+i;b.visible=b.active=at<p.to();
            if(b.visible){var o=matches.get(at);b.setMessage(Component.literal((Objects.equals(o.id(),selected)?"✓  ":"")+o.label().getString()));}}
        prev.active=p.previous();next.active=p.next();
    }
    @Override protected boolean scrollUi(double x,double y,double h,double v){if(v!=0){page+=v>0?-1:1;refresh();}return true;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        var c=V5MapChrome.current();V5MapChrome.surface(g,new MapHudLayout.Rect(left,4,panel,Math.max(1,ui.height()-8)),c);
        V5MapChrome.text(g,font,title.getString(),left+8,12,panel-16,c.ink());super.renderUi(g,mx,my,partial);
        if(matches.isEmpty())V5MapChrome.text(g,font,Component.translatable("cartograph_v4.icons.empty").getString(),left+8,55,panel-16,c.muted());
    }
}
