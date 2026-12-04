package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapBookPageLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.List;

/** Physical field atlas. M remains a direct world-map shortcut; right-clicking reads only purchased atlas pages. */
public final class MapBookItem extends Item {
    public MapBookItem(Properties properties){super(properties.stacksTo(1));}
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        ItemStack stack=player.getItemInHand(hand);
        if(!CartographV4Dev.supportsSurface(level))return InteractionResultHolder.fail(stack);
        if(!MapBookData.bind(stack,player.getBlockX(),player.getBlockZ(),level.dimension().location().toString()))
            return InteractionResultHolder.fail(stack);
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
    /** Vanilla inventory right-click, identical on client and authoritative server.
     * One actual compass is stored, including its custom components. */
    @Override public boolean overrideOtherStackedOnMe(ItemStack book,ItemStack cursor,net.minecraft.world.inventory.Slot slot,
            net.minecraft.world.inventory.ClickAction action,Player player,net.minecraft.world.entity.SlotAccess access){
        if(action!=net.minecraft.world.inventory.ClickAction.SECONDARY||book.getCount()!=1||!slot.allowModification(player))return false;
        if(cursor.is(Items.COMPASS)){
            if(MapBookData.installCompass(book,cursor,player.registryAccess()))cursor.shrink(1);
            return true;
        }
        if(cursor.isEmpty()&&MapBookData.hasCompass(book)){
            var compass=MapBookData.installedCompass(book,player.registryAccess());
            if(!compass.isEmpty()&&access.set(compass))MapBookData.clearCompass(book);
            return true;
        }
        return false;
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> tooltip,TooltipFlag flag){
        super.appendHoverText(stack,context,tooltip,flag);
        tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.pages",MapBookData.pages(stack),MapBookPageLayout.MAX_PAGES));
        tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.area",MapBookPageLayout.PAGE_BLOCKS,MapBookPageLayout.PAGE_BLOCKS));
        int ink=MapBookData.ink(stack).balance();
        tooltip.add(Component.translatable("cartograph_v4.book.ink",ink/10+"."+ink%10));
        var pigment=MapBookData.pigment(stack);
        tooltip.add(Component.translatable("cartograph_v4.book.pigment_balance",pigment.balance()/10+"."+pigment.balance()%10,pigment.drawnChunks()));
        var glow=MapBookData.glow(stack);
        tooltip.add(Component.translatable("cartograph_v4.book.glow_balance",glow.balance()/10+"."+glow.balance()%10,glow.markers().size()));
        tooltip.add(Component.translatable(MapBookData.hasCompass(stack)?"cartograph_v4.book.compass_installed":"cartograph_v4.book.compass_missing"));
        tooltip.add(Component.translatable("cartograph_v4.book.compass_hint"));
        tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.hud"));
        if(!MapBookData.dimension(stack).isEmpty())tooltip.add(Component.translatable("cartograph_v4.book.dimension",MapBookData.dimension(stack)));
        if(MapBookData.hasOrigin(stack))tooltip.add(Component.translatable("item.cartograph_v4_dev.map_book.tooltip.origin",MapBookData.originPageX(stack),MapBookData.originPageZ(stack)));
    }
}
