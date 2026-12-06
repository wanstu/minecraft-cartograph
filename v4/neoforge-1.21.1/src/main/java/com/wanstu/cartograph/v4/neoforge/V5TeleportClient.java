package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.client.Minecraft;

final class V5TeleportClient {
    private V5TeleportClient(){}
    static void accept(V5TeleportProtocol.Reply reply){
        var screen=Minecraft.getInstance().screen;
        if(screen instanceof V5TeleportScreen teleport)teleport.accept(reply.requestId(),reply.result());
    }
}
