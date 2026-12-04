package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import java.util.UUID;

final class V4BookGlowAction {
    private V4BookGlowAction(){}
    static void request(MinecraftServer server,UUID playerId,InteractionHand hand,String dimension,int ox,int oz,UUID markerId){
        if(server==null)return;
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(playerId);
            var io=CartographV4Dev.localPresentation(server);
            if(p==null||p.isSpectator()||io==null||!p.level().dimension().location().toString().equals(dimension))return;
            ItemStack book=p.getItemInHand(hand);
            if(!matches(book,dimension,ox,oz))return;
            if(MapBookData.glow(book).markers().contains(markerId))return;
            if(MapBookData.glow(book).balance()<com.wanstu.cartograph.v4.MapBookGlow.COST_TENTHS){
                p.displayClientMessage(Component.translatable("cartograph_v4.book.glow_insufficient"),true);return;
            }
            io.markers(dimension).thenAccept(snapshot->server.execute(()->{
                if(server.getPlayerList().getPlayer(playerId)!=p||p.isSpectator()||CartographV4Dev.localPresentation(server)!=io||
                    p.getItemInHand(hand)!=book||!p.level().dimension().location().toString().equals(dimension)||!matches(book,dimension,ox,oz))return;
                for(var marker:snapshot.active())if(marker.id().equals(markerId)){
                    if(MapBookData.upgradeGlow(book,marker))p.containerMenu.broadcastChanges();
                    return;
                }
            }));
        });
    }
    private static boolean matches(ItemStack book,String dim,int ox,int oz){
        return book.is(MapBookRegistry.MAP_BOOK.get())&&MapBookData.hasOrigin(book)&&MapBookData.dimension(book).equals(dim)&&MapBookData.originPageX(book)==ox&&MapBookData.originPageZ(book)==oz;
    }
}
