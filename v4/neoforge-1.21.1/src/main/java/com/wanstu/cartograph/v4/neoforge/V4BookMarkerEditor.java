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
    private int colorIndex;
    private static final int[] COLORS={0xffcc55,0xffffff,0x72b9e8,0x76c78a,0xec7373,0xc1a1ed};
    private CompletableFuture<MarkerStore.Snapshot> pending;
    private String error;
    V4BookMarkerEditor(V4MapBookScreen book,V4MapSession session,MapBookAnnotations.Block block){
        super(book,()->session.display,label("new_marker"),4);this.book=book;this.session=session;this.block=block;
    }
    private Component iconLabel(){return Component.translatable("cartograph_v4.editor.icon",label("icon."+icon.name().toLowerCase(java.util.Locale.ROOT)));}
    private Component categoryLabel(){return Component.translatable("cartograph_v4.editor.category",Component.translatable("cartograph_v4.marker.category."+category.name().toLowerCase(java.util.Locale.ROOT)));}
    private Component colorLabel(){return Component.translatable("cartograph_v4.editor.color",String.format("#%06X",COLORS[colorIndex]));}
    @Override void buildFields(){
        name=field(0,0,1,"name",80,name==null?"":name.getValue());
        description=field(1,0,1,"description",512,description==null?"":description.getValue());
        button(2,0,2,iconLabel(),b->{icon=MarkerStore.Icon.values()[(icon.ordinal()+1)%MarkerStore.Icon.values().length];b.setMessage(iconLabel());});
        button(2,1,2,colorLabel(),b->{colorIndex=(colorIndex+1)%COLORS.length;b.setMessage(colorLabel());});
        button(3,0,1,categoryLabel(),b->{category=MarkerStore.Category.values()[(category.ordinal()+1)%MarkerStore.Category.values().length];b.setMessage(categoryLabel());});
        button(-1,0,2,label("save"),b->save());button(-1,1,2,label("cancel"),b->onClose());
    }
    private void save(){
        if(waiting())return;
        try{
            new MarkerStore.Marker(java.util.UUID.randomUUID(),block.x(),0,block.z(),name.getValue(),description.getValue(),icon,COLORS[colorIndex],category);
            pending=book.createMarker(block,name.getValue(),description.getValue(),icon,COLORS[colorIndex],category);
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
