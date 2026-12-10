package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.neoforge.mixin.FontAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.resources.ResourceLocation;

/** Only Cartograph screens redirect the default glyph style. The global game
 * font and explicit resource-pack fonts remain untouched. */
final class V5Fonts {
    private static final ResourceLocation UI=ResourceLocation.fromNamespaceAndPath("cartograph_v4_dev","ui");
    private static Font source, local;
    private V5Fonts(){}
    static Font ui(){
        Font vanilla=Minecraft.getInstance().font;
        if(vanilla!=source||local==null){
            source=vanilla;
            FontAccess access=(FontAccess)vanilla;
            local=new Font(id->{
                if(Minecraft.DEFAULT_FONT.equals(id)){
                    var custom=access.cartograph$fontSet(UI);
                    if(UI.equals(custom.name()))return custom;
                }
                return access.cartograph$fontSet(id);
            },false);
        }
        return local;
    }
}
