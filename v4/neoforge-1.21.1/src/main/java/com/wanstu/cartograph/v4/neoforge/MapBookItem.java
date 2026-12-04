package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapBookPageLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.List;

/** Physical field atlas. M remains a direct world-map shortcut; right-clicking the book does the same. */
public final class MapBookItem extends Item {
    public MapBookItem(Properties properties){super(properties.stacksTo(1));}
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        ItemStack stack=player.getItemInHand(hand);
        MapBookData.ensureOrigin(stack,player.getBlockX(),player.getBlockZ());
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> tooltip,TooltipFlag flag){
        super.appendHoverText(stack,context,tooltip,flag);
        tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.pages",MapBookData.pages(stack),MapBookPageLayout.MAX_PAGES));
        tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.area",MapBookPageLayout.PAGE_BLOCKS,MapBookPageLayout.PAGE_BLOCKS));
        tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.hud"));
        if(MapBookData.hasOrigin(stack))tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.origin",MapBookData.originPageX(stack),MapBookData.originPageZ(stack)));
    }
}
