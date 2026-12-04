package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;

/** Book-only position permission and aperture clipping, shared by reader and HUD. */
final class V4BookPosition {
    private V4BookPosition(){}
    static boolean visible(ItemStack book,Player player,MapBookPageLayout.Bounds b){
        return player!=null&&MapBookData.hasCompass(book)&&MapBookData.dimension(book).equals(player.level().dimension().location().toString())&&MapBookAnnotations.contains(b,player.getX(),player.getZ());
    }
    static void draw(GuiGraphics g,ItemStack book,Player player,MapBookPageLayout.Bounds b,int x,int y,int side){
        if(!visible(book,player,b))return;
        int px=x+(int)((player.getX()-b.minX())*side/128.),py=y+(int)((player.getZ()-b.minZ())*side/128.);
        g.fill(Math.max(x,px-2),Math.max(y,py-2),Math.min(x+side,px+3),Math.min(y+side,py+3),0xff20252b);
        g.fill(Math.max(x,px-1),Math.max(y,py-1),Math.min(x+side,px+2),Math.min(y+side,py+2),0xffffffff);
    }
}
