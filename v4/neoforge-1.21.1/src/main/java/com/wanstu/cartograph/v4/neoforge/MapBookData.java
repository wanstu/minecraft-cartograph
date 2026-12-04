package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapBookPageLayout;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Durable per-item map-book state. Kept in vanilla CUSTOM_DATA so the item can be moved between inventories. */
public final class MapBookData {
    private static final String PAGES="cartograph_v4_pages";
    private static final String DIMENSION="cartograph_v4_dimension";
    private static final String ORIGIN_SET="cartograph_v4_origin_set";
    private static final String ORIGIN_X="cartograph_v4_origin_page_x";
    private static final String ORIGIN_Z="cartograph_v4_origin_page_z";
    private MapBookData(){}
    public static int pages(ItemStack stack){
        if(stack==null||stack.isEmpty())return 0;
        CompoundTag tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return tag.contains(PAGES)?MapBookPageLayout.clampPages(tag.getInt(PAGES)):1;
    }
    public static boolean addPage(ItemStack stack){
        int current=pages(stack);
        if(current<1||current>=MapBookPageLayout.MAX_PAGES)return false;
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putInt(PAGES,current+1));
        return true;
    }
    public static boolean hasOrigin(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBoolean(ORIGIN_SET);
    }
    public static String dimension(ItemStack stack){
        if(stack==null||stack.isEmpty())return "";
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getString(DIMENSION);
    }
    /** First valid use binds coordinates and dimension. An existing prototype
     * origin without a dimension is bound once without moving the origin. */
    public static boolean bind(ItemStack stack,int blockX,int blockZ,String dimension){
        if(stack==null||stack.isEmpty()||net.minecraft.resources.ResourceLocation.tryParse(dimension)==null)return false;
        String existing=dimension(stack);
        if(!existing.isEmpty())return existing.equals(dimension)&&hasOrigin(stack);
        int x=MapBookPageLayout.originPageX(blockX),z=MapBookPageLayout.originPageZ(blockZ);
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{
            if(!t.getBoolean(ORIGIN_SET)){
                t.putBoolean(ORIGIN_SET,true);t.putInt(ORIGIN_X,x);t.putInt(ORIGIN_Z,z);
                if(!t.contains(PAGES))t.putInt(PAGES,1);
            }
            t.putString(DIMENSION,dimension);
        });
        return true;
    }
    public static int originPageX(ItemStack stack){
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getInt(ORIGIN_X);
    }
    public static int originPageZ(ItemStack stack){
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getInt(ORIGIN_Z);
    }
}
