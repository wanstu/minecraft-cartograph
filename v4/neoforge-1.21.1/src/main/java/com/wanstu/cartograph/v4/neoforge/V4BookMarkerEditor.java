package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.concurrent.CompletableFuture;

final class V4BookMarkerEditor extends V4AnnotationPanel {
    private final V4MapBookScreen book;
    private final V4MapSession session;
    private final MapBookAnnotations.Block block;
    private EditBox name,description;
    private MarkerStore.Icon icon=MarkerStore.Icon.POINT;
    private MarkerStore.Category category=MarkerStore.Category.GENERAL;
    private String customCategoryId;
    private int color=0xffcc55;
    private final MarkerStore.Marker original;
    private boolean deleteConfirmation,createGlow;
    private static final int[] COLORS={0xffcc55,0xffffff,0x72b9e8,0x76c78a,0xec7373,0xc1a1ed};
    private CompletableFuture<MarkerStore.Snapshot> pending;
    private String error;
    V4BookMarkerEditor(V4MapBookScreen book,V4MapSession session,MapBookAnnotations.Block block){
        this(book,session,block,null);
    }
    V4BookMarkerEditor(V4MapBookScreen book,V4MapSession session,MapBookAnnotations.Block block,MarkerStore.Marker original){
        super(book,()->session.display,label(original==null?"new_marker":"edit_marker"),5);
        this.book=book;this.session=session;this.block=block;this.original=original;
        if(original!=null){icon=original.icon();category=original.category();customCategoryId=original.customCategoryId();color=original.color();}
    }
    private Component iconLabel(){return Component.translatable("cartograph_v4.editor.icon",label("icon."+icon.name().toLowerCase(java.util.Locale.ROOT)));}
    private String categoryId(){return customCategoryId==null?MarkerStore.builtinId(category):customCategoryId;}
    private java.util.List<String> categoryIds(){
        var ids=new java.util.ArrayList<String>();for(var c:MarkerStore.Category.values())ids.add(MarkerStore.builtinId(c));
        if(session.markers.snapshot!=null)for(var c:session.markers.snapshot.categories())ids.add(c.id());
        return ids;
    }
    private Component categoryName(){
        if(customCategoryId!=null&&session.markers.snapshot!=null)for(var c:session.markers.snapshot.categories())if(c.id().equals(customCategoryId))return Component.literal(c.name());
        return Component.translatable("cartograph_v4.marker.category."+category.name().toLowerCase(java.util.Locale.ROOT));
    }
    private Component categoryLabel(){return Component.translatable("cartograph_v4.editor.category",categoryName());}
    private void cycleCategory(net.minecraft.client.gui.components.Button button){
        var ids=categoryIds();if(ids.isEmpty())return;int at=ids.indexOf(categoryId());String next=ids.get((at+1)%ids.size());
        if(MarkerStore.isBuiltinId(next)){category=MarkerStore.Category.valueOf(next.substring(8));customCategoryId=null;}
        else{category=MarkerStore.Category.GENERAL;customCategoryId=next;}
        button.setMessage(categoryLabel());
    }
    private MarkerStore.Marker marker(java.util.UUID id,int x,int y,int z,String markerName,String markerDescription){
        return customCategoryId==null?new MarkerStore.Marker(id,x,y,z,markerName,markerDescription,icon,color,category):
            new MarkerStore.Marker(id,x,y,z,markerName,markerDescription,icon,color,customCategoryId);
    }
    private Component colorLabel(){return Component.translatable("cartograph_v4.editor.color",String.format("#%06X",color));}
    @Override void buildFields(){
        name=field(0,0,1,"name",80,name==null?(original==null?"":original.name()):name.getValue());
        description=field(1,0,1,"description",512,description==null?(original==null?"":original.description()):description.getValue());
        button(2,0,2,iconLabel(),b->minecraft.setScreen(new V5MarkerIconPicker(this,session,icon,color,name.getValue(),value->icon=value)));
        button(2,1,2,colorLabel(),b->minecraft.setScreen(new V5ColorPicker(this,()->session.display,color,value->color=value)));
        button(3,0,1,categoryLabel(),this::cycleCategory);
        int count=original==null?2:3;
        button(-1,0,count,label("save"),b->save());button(-1,1,count,label("cancel"),b->onClose());
        if(original==null){
            button(4,0,1,createMode(),b->{createGlow=!createGlow;b.setMessage(createMode());});
        }
        if(original!=null){
            button(4,0,1,Component.translatable(book.glowing(original.id())?"cartograph_v4.book.glow_enabled":"cartograph_v4.book.glow_upgrade",V4BookConfig.glow().charge()/10.0),b->{
                if(waiting()||book.glowing(original.id()))return;
                book.upgradeMarker(original.id());minecraft.setScreen(book);
            });
            button(-1,2,count,label(deleteConfirmation?"confirm":"delete"),b->{
                if(waiting())return;
                if(!deleteConfirmation){deleteConfirmation=true;b.setMessage(label("confirm"));return;}
                pending=book.changeMarker(original,new MarkerStore.Change(MarkerStore.Action.DELETE,original.id(),null));error=null;
            });
        }
    }
    private Component createMode(){
        return createGlow?Component.translatable("cartograph_v4.book.create_glow",V4BookConfig.glow().charge()/10.0):Component.translatable("cartograph_v4.book.create_normal");
    }
    private void save(){
        if(waiting())return;
        try{
            marker(java.util.UUID.randomUUID(),block.x(),0,block.z(),name.getValue(),description.getValue());
            if(original==null)pending=book.createMarker(block,name.getValue(),description.getValue(),icon,color,categoryId(),createGlow);
            else {
                var edited=marker(original.id(),original.x(),original.y(),original.z(),name.getValue(),description.getValue());
                pending=book.changeMarker(original,new MarkerStore.Change(MarkerStore.Action.UPSERT,original.id(),edited));
            }
            error=null;
        }catch(IllegalArgumentException ex){error=label("invalid_marker").getString();}
    }
    @Override public void tick(){
        if(pending==null||!pending.isDone())return;
        try{session.markers.snapshot=pending.join();session.markers.reload();pending=null;minecraft.setScreen(book);}
        catch(RuntimeException ex){pending=null;error=Component.translatable("cartograph_v4.book.marker_failed").getString();}
    }
    @Override boolean waiting(){return pending!=null;}
    @Override boolean hasError(){return error!=null;}
    @Override String status(){return waiting()?label("saving").getString():error!=null?error:block.x()+", "+block.z();}
}
