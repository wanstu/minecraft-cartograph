package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Server-authoritative, throttled archive-only survey. At most one outstanding
 * L0 read per server. Held books are scanned round robin; no chunk loading. */
final class V4BookSurvey {
    private record Pending(ServerPlayer player,ItemStack book,String dim,int ox,int oz,int page,int tile,
                           CompletableFuture<MapCursorProbe.Observation> read){}
    private Pending pending;
    private int ticks,playerCursor;
    private final Map<UUID,Integer> cursors=new HashMap<>();
    private static ItemStack held(ServerPlayer p){
        for(var b:List.of(p.getMainHandItem(),p.getOffhandItem()))
            if(b.is(MapBookRegistry.MAP_BOOK.get())&&MapBookData.hasOrigin(b)&&
                MapBookData.dimension(b).equals(p.level().dimension().location().toString()))return b;
        return ItemStack.EMPTY;
    }
    void tick(MinecraftServer server,WorldIoService io){
        if(pending!=null){
            if(!pending.read.isDone())return;
            var job=pending;pending=null;
            var p=job.player;var book=job.book;
            if(server.getPlayerList().getPlayer(p.getUUID())==p&&!p.isSpectator()&&held(p)==book&&
                job.dim.equals(MapBookData.dimension(book))&&job.ox==MapBookData.originPageX(book)&&job.oz==MapBookData.originPageZ(book)){
                try{
                    var result=job.read.join();
                    long observed=MapBookInk.observedChunks(result.page(),job.tile);
                    boolean changed=MapBookData.reveal(book,job.page,observed);
                    changed|=MapBookData.colorSurveyed(book);
                    if(changed)p.containerMenu.broadcastChanges();
                }catch(java.util.concurrent.CompletionException|java.util.concurrent.CancellationException ignored){}
            }
        }
        if(++ticks%5!=0)return;
        var players=server.getPlayerList().getPlayers();
        cursors.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        for(int n=0;n<players.size();n++){
            var p=players.get(Math.floorMod(playerCursor++,players.size()));
            if(p.isSpectator()||!CartographV4Dev.supportsSurface(p.level()))continue;
            var book=held(p);if(book.isEmpty())continue;
            if(MapBookData.colorSurveyed(book))p.containerMenu.broadcastChanges();
            var ink=MapBookData.ink(book);if(!MapBookData.canSurvey(book,ink)||io.failed()||io.queued()>4)continue;
            int count=MapBookData.pages(book),total=count*16;
            int start=Math.floorMod(cursors.getOrDefault(p.getUUID(),0),total);
            for(int i=0;i<total;i++){
                int index=(start+i)%total,page=index/16,tile=index%16;
                long mask=MapBookInk.tileMask(tile);
                if((ink.pageMask(page)&mask)==mask)continue;
                int ox=MapBookData.originPageX(book),oz=MapBookData.originPageZ(book);
                String dim=MapBookData.dimension(book);
                var key=MapBookPageLayout.renderKeys(ox,oz,page).get(tile);
                cursors.put(p.getUUID(),(index+1)%total);
                pending=new Pending(p,book,dim,ox,oz,page,tile,io.cursorPage(dim,key));
                return;
            }
        }
    }
}
