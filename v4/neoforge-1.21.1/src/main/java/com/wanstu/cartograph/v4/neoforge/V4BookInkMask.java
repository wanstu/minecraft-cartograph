package com.wanstu.cartograph.v4.neoforge;
import net.minecraft.client.gui.GuiGraphics;

/** Paper-colored occlusion for uninked chunks. Applied after map annotations
 * so neither land nor labels leak through an unpurchased drawing. */
final class V4BookInkMask {
    static void draw(GuiGraphics g,int x,int y,int side,long inked){
        for(int z=0;z<8;z++)for(int cx=0;cx<8;cx++)
            if((inked&(1L<<(z*8+cx)))==0)
                g.fill(x+cx*side/8,y+z*side/8,x+(cx+1)*side/8,y+(z+1)*side/8,0xffd6c5a3);
    }
}
