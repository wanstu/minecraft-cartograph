package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.client.Minecraft;

final class V5TeleportClient {
    private V5TeleportClient(){}
    static void accept(V5TeleportProtocol.Reply reply){
        var screen=Minecraft.getInstance().screen;
        if(screen instanceof V5TeleportScreen teleport&&teleport.accept(reply.requestId(),reply.result()))return;
        if(reply.result()==com.wanstu.cartograph.v4.MapTeleport.Result.SUCCESS&&Minecraft.getInstance().player!=null)
            Minecraft.getInstance().player.displayClientMessage(net.minecraft.network.chat.Component.translatable("cartograph_v4.teleport.success"),true);
    }
}
