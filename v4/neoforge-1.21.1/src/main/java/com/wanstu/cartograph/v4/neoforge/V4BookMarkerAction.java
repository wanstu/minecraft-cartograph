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
        var result=new CompletableFuture<MarkerStore.Snapshot>();
        if(server==null){result.completeExceptionally(new IllegalStateException("No local server"));return result;}
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(player);var io=CartographV4Dev.localPresentation(server);
            if(p==null||p.isSpectator()||io==null||!p.level().dimension().location().toString().equals(dim)){
                result.completeExceptionally(new IllegalStateException("Unavailable"));return;
            }
            var book=p.getItemInHand(hand);
            if(!allowed(book,dim,ox,oz,page,x,z)){result.completeExceptionally(new IllegalStateException("Unsurveyed"));return;}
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
                    var marker=new MarkerStore.Marker(UUID.randomUUID(),x,(int)entry.stats().surfaceSum(),z,name,description,icon,color,category);
                    io.changeMarker(dim,snapshot.revision(),new MarkerStore.Change(MarkerStore.Action.UPSERT,marker.id(),marker))
                        .whenComplete((saved,ex)->{if(ex==null)result.complete(saved);else result.completeExceptionally(ex);});
                }catch(RuntimeException ex){result.completeExceptionally(ex);}
            }));
        });
        return result;
    }
}
