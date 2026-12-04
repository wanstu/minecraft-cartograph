package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Read-only north-up HUD for a bound atlas held in either hand. */
final class V4HandheldMap {
    private int originX,originZ,page=-1;
    private List<RegionPageStore.Key> keys=List.of();
    private boolean active;
    private int draws;
    boolean active(){return active;}
    int page(){return page;}
    int draws(){return draws;}
    static ItemStack held(Minecraft mc,String dimension){
        if(mc.player==null||mc.screen!=null||mc.options.hideGui||mc.player.isSpectator())return ItemStack.EMPTY;
        for(var stack:List.of(mc.player.getMainHandItem(),mc.player.getOffhandItem()))
            if(stack.is(MapBookRegistry.MAP_BOOK.get())&&MapBookData.hasOrigin(stack)&&MapBookData.dimension(stack).equals(dimension))
                return stack;
        return ItemStack.EMPTY;
    }
    boolean eligible(Minecraft mc,V4MapSession session){
        return session!=null&&mc.level!=null&&session.dimension.equals(mc.level.dimension().location().toString())&&
            session.io==CartographV4Dev.localPresentation(mc.getSingleplayerServer())&&!held(mc,session.dimension).isEmpty();
    }
    void reset(){page=-1;keys=List.of();active=false;}
    void draw(GuiGraphics g,Minecraft mc,V4MapSession session){
        if(!eligible(mc,session))return;
        var book=held(mc,session.dimension);
        int w=g.guiWidth(),h=g.guiHeight(),side=Math.min(96,Math.min(w/3,h/3));
        if(side<32)return;
        int ox=MapBookData.originPageX(book),oz=MapBookData.originPageZ(book);
        int next=MapBookPageLayout.pageAt(ox,oz,MapBookData.pages(book),mc.player.getX(),mc.player.getZ());
        int x=w-side-8,y=8;
        if(next<0){
            // Outside the purchased pages show only a message, not unexplored geography.
            var message=Component.translatable("cartograph_v4.book.outside");
            g.drawString(mc.font,message,Math.max(4,w-8-mc.font.width(message)),y,0xffecdcb8,true);
            if(active)session.pages.suspend();
            reset();return;
        }
        if(next!=page||ox!=originX||oz!=originZ){
            originX=ox;originZ=oz;page=next;keys=MapBookPageLayout.renderKeys(ox,oz,page);
        }
        var b=MapBookPageLayout.bounds(ox,oz,page);
        var camera=new MapCamera(b.minX()+64.,64,b.minZ()+64.,side/128.,0,90);
        g.fill(x-2,y-2,x+side+2,y+side+2,0xffbba681);
        g.fill(x,y,x+side,y+side,0xff34393d);
        session.prepareBook(keys,MapBookData.colorMask(book,page));
        g.flush();g.enableScissor(x,y,x+side,y+side);g.pose().pushPose();
        try{
            g.pose().translate(x+side/2.-w/2.,y+side/2.-h/2.,0);
            session.draw(g,keys,camera,new MapProjection(camera),w,h,new MapHudLayout(w,h,false));
            g.flush();
        }finally{g.pose().popPose();g.disableScissor();}
        V4BookInkMask.draw(g,x,y,side,MapBookData.ink(book).pageMask(page));
        var glowing=MapBookData.glow(book).markers();
        if(!glowing.isEmpty()&&session.markers.snapshot!=null){
            long surveyed=MapBookData.ink(book).pageMask(page);int drawn=0;
            for(var marker:session.markers.snapshot.active()){
                if(!glowing.contains(marker.id())||!session.layers.markerVisible(marker)||!MapBookGlow.surveyed(b,surveyed,marker.x(),marker.z()))continue;
                int mx=x+(int)((marker.x()+.5-b.minX())*side/128.),my=y+(int)((marker.z()+.5-b.minZ())*side/128.);
                g.fill(Math.max(x,mx-2),Math.max(y,my-2),Math.min(x+side,mx+3),Math.min(y+side,my+3),0xfff9d66b);
                if(++drawn>=128)break;
            }
        }
        // The player dot is deliberately independent of the terrain sample readiness.
        int px=x+(int)((mc.player.getX()-b.minX())*side/128.),py=y+(int)((mc.player.getZ()-b.minZ())*side/128.);
        g.fill(Math.max(x,px-2),Math.max(y,py-2),Math.min(x+side,px+3),Math.min(y+side,py+3),0xff20252b);
        g.fill(Math.max(x,px-1),Math.max(y,py-1),Math.min(x+side,px+2),Math.min(y+side,py+2),0xffffffff);
        g.drawCenteredString(mc.font,Component.translatable("cartograph_v4.book.page",page+1,MapBookData.pages(book)),x+side/2,y+side+4,0xffecdcb8);
        active=true;draws++;
    }
}
