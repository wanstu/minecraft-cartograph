package com.wanstu.cartograph.v4.neoforge.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Client-only bridge to vanilla's reload-aware font resolver. */
@Mixin(Font.class)
public interface FontAccess {
    @Invoker("getFontSet")
    FontSet cartograph$fontSet(ResourceLocation id);
}
