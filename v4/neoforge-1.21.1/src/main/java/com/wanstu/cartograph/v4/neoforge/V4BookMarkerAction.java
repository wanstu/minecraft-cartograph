package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class V4BookMarkerAction {
    private V4BookMarkerAction(){}
    private record Source(MapCursorProbe.Observation observation,MarkerStore.Snapshot snapshot){}
    static boolean allowed(ItemStack book,String dim,int ox,int oz,int page,int x,int z){
        return book.is(MapBookRegistry.MAP_BOOK.get())&&MapBookData.hasOrigin(book)&&MapBookData.dimension(book).equals(dim)
            &&MapBookData.originPageX(book)==ox&&MapBookData.originPageZ(book)==oz&&page>=0&&page<MapBookData.pages(book)
            &&MapBookGlow.surveyed(MapBookPageLayout.bounds(ox,oz,page),MapBookData.ink(book).pageMask(page),x,z);
    }
    static CompletableFuture<MarkerStore.Snapshot> create(MinecraftServer server,UUID player,InteractionHand hand,String dim,int ox,int oz,int page,int x,int z,String name,String description,MarkerStore.Icon icon,int color,MarkerStore.Category category){
        return create(server,player,hand,dim,ox,oz,page,x,z,name,description,icon,color,category,false);
    }
    static CompletableFuture<MarkerStore.Snapshot> create(MinecraftServer server,UUID player,InteractionHand hand,String dim,int ox,int oz,int page,int x,int z,String name,String description,MarkerStore.Icon icon,int color,MarkerStore.Category category,boolean glowing){
        return create(server,player,hand,dim,ox,oz,page,x,z,name,description,icon,color,MarkerStore.builtinId(category),glowing);
    }
    static CompletableFuture<MarkerStore.Snapshot> create(MinecraftServer server,UUID player,InteractionHand hand,String dim,int ox,int oz,int page,int x,int z,String name,String description,MarkerStore.Icon icon,int color,String categoryId,boolean glowing){
        var result=new CompletableFuture<MarkerStore.Snapshot>();
        if(server==null){result.completeExceptionally(new IllegalStateException("No local server"));return result;}
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(player);var io=CartographV4Dev.localPresentation(server);
            if(p==null||p.isSpectator()||io==null||!p.level().dimension().location().toString().equals(dim)){
                result.completeExceptionally(new IllegalStateException("Unavailable"));return;
            }
            var book=p.getItemInHand(hand);
            if(!allowed(book,dim,ox,oz,page,x,z)){result.completeExceptionally(new IllegalStateException("Unsurveyed"));return;}
            if(glowing&&!MapBookData.canCreateGlow(book)){result.completeExceptionally(new IllegalStateException("Glow ink insufficient"));return;}
            var cell=new GeographicPyramid.Cell(0,x,z);
            var key=RegionPageStore.Key.of(cell);
            io.cursorPage(dim,key).thenCombine(io.markers(dim),Source::new).whenComplete((data,error)->server.execute(()->{
                if(error!=null){result.completeExceptionally(error);return;}
                if(server.getPlayerList().getPlayer(player)!=p||p.isSpectator()||CartographV4Dev.localPresentation(server)!=io||
                    p.getItemInHand(hand)!=book||!p.level().dimension().location().toString().equals(dim)||!allowed(book,dim,ox,oz,page,x,z)){
                    result.completeExceptionally(new IllegalStateException("Atlas changed"));return;
                }
                try{
                    var obs=data.observation();var snapshot=data.snapshot();
                    var entry=obs.page().entryAt(RegionPageStore.Key.slot(cell));
                    if(entry==null||entry.stats().surfaceCount()!=1)throw new IllegalStateException("No observed surface");
                    if(glowing&&!MapBookData.canCreateGlow(book))throw new IllegalStateException("Glow ink insufficient");
                    var marker=MarkerStore.isBuiltinId(categoryId)?new MarkerStore.Marker(UUID.randomUUID(),x,(int)entry.stats().surfaceSum(),z,name,description,icon,color,MarkerStore.Category.valueOf(categoryId.substring(8))):new MarkerStore.Marker(UUID.randomUUID(),x,(int)entry.stats().surfaceSum(),z,name,description,icon,color,categoryId);
                    io.changeMarker(dim,snapshot.revision(),new MarkerStore.Change(MarkerStore.Action.UPSERT,marker.id(),marker))
                        .whenComplete((saved,ex)->{
                            if(ex!=null){result.completeExceptionally(ex);return;}
                            if(!glowing){result.complete(saved);return;}
                            server.execute(()->{
                                // Commit the ordinary marker before any debit. If the atlas
                                // changed during IO, retain the ordinary marker and notify.
                                boolean valid=server.getPlayerList().getPlayer(player)==p&&!p.isSpectator()&&
                                    CartographV4Dev.localPresentation(server)==io&&p.getItemInHand(hand)==book&&
                                    p.level().dimension().location().toString().equals(dim)&&allowed(book,dim,ox,oz,page,x,z);
                                if(valid&&MapBookData.upgradeGlow(book,marker))p.containerMenu.broadcastChanges();
                                else if(server.getPlayerList().getPlayer(player)==p)
                                    p.displayClientMessage(net.minecraft.network.chat.Component.translatable("cartograph_v4.book.glow_create_fallback"),false);
                                result.complete(saved);
                            });
                        });
                }catch(RuntimeException ex){result.completeExceptionally(ex);}
            }));
        });
        return result;
    }
    /** Existing marker edits preserve its UUID and coordinates. Reject stale drafts. */
    static CompletableFuture<MarkerStore.Snapshot> change(MinecraftServer server,UUID player,InteractionHand hand,String dim,int ox,int oz,int page,MarkerStore.Marker original,MarkerStore.Change change){
        var result=new CompletableFuture<MarkerStore.Snapshot>();
        if(server==null||!original.id().equals(change.id())||
            (change.action()!=MarkerStore.Action.UPSERT&&change.action()!=MarkerStore.Action.DELETE)){
            result.completeExceptionally(new IllegalArgumentException("Invalid marker edit"));return result;
        }
        if(change.action()==MarkerStore.Action.UPSERT&&(change.marker().x()!=original.x()||change.marker().y()!=original.y()||change.marker().z()!=original.z())){
            result.completeExceptionally(new IllegalArgumentException("Cannot move atlas marker"));return result;
        }
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(player);var io=CartographV4Dev.localPresentation(server);
            if(p==null||p.isSpectator()||io==null||!p.level().dimension().location().toString().equals(dim)){
                result.completeExceptionally(new IllegalStateException("Unavailable"));return;
            }
            var book=p.getItemInHand(hand);
            if(!allowed(book,dim,ox,oz,page,original.x(),original.z())){
                result.completeExceptionally(new IllegalStateException("Unsurveyed"));return;
            }
            io.markers(dim).whenComplete((snapshot,error)->server.execute(()->{
                if(error!=null){result.completeExceptionally(error);return;}
                if(server.getPlayerList().getPlayer(player)!=p||p.isSpectator()||CartographV4Dev.localPresentation(server)!=io||
                    p.getItemInHand(hand)!=book||!p.level().dimension().location().toString().equals(dim)||
                    !allowed(book,dim,ox,oz,page,original.x(),original.z())||!snapshot.active().contains(original)){
                    result.completeExceptionally(new IllegalStateException("Atlas or marker changed"));return;
                }
                io.changeMarker(dim,snapshot.revision(),change).whenComplete((saved,ex)->{
                    if(ex==null)result.complete(saved);else result.completeExceptionally(ex);
                });
            }));
        });
        return result;
    }
}
