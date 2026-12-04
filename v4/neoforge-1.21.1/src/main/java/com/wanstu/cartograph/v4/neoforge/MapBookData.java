package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapBookPageLayout;
import com.wanstu.cartograph.v4.MapBookInk;
import com.wanstu.cartograph.v4.MapBookResourceRules;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Durable per-item map-book state. Kept in vanilla CUSTOM_DATA so the item can be moved between inventories. */
public final class MapBookData {
    private static final String INK="cartograph_v4_ink_tenths";
    private static final String INKED="cartograph_v4_inked_chunks";
    private static final String INK_UNLOCKED="cartograph_v4_ink_unlocked",PIGMENT_UNLOCKED="cartograph_v4_pigment_unlocked",GLOW_UNLOCKED="cartograph_v4_glow_unlocked";
    private static boolean unlocked(ItemStack stack,String key,boolean legacy){
        return legacy||stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBoolean(key);
    }
    private static boolean unlocked(ItemStack stack,String key,MapBookInk.State state){
        return unlocked(stack,key,state.balance()>0||state.drawnChunks()>0);
    }
    private static boolean glowUnlocked(ItemStack stack,com.wanstu.cartograph.v4.MapBookGlow.State state){
        return unlocked(stack,GLOW_UNLOCKED,state.balance()>0||!state.markers().isEmpty());
    }
    static boolean canSurvey(ItemStack stack,MapBookInk.State state){
        return V4BookConfig.ink().canSpend(state.balance(),unlocked(stack,INK_UNLOCKED,state));
    }
    static boolean canCreateGlow(ItemStack stack){
        return canGlow(stack)&&glow(stack).markers().size()<com.wanstu.cartograph.v4.MapBookGlow.MAX_MARKERS;
    }
    static boolean canGlow(ItemStack stack){
        var state=glow(stack);return V4BookConfig.glow().canSpend(state.balance(),glowUnlocked(stack,state));
    }
    static String resourceBalance(ItemStack stack,MapBookResourceRules rules,boolean unlocked,int balance){
        return rules.permanent()&&unlocked?"∞":balance/10+"."+balance%10;
    }
    static String inkDisplay(ItemStack stack){var s=ink(stack);return resourceBalance(stack,V4BookConfig.ink(),unlocked(stack,INK_UNLOCKED,s),s.balance());}
    static String pigmentDisplay(ItemStack stack){var s=pigment(stack);return resourceBalance(stack,V4BookConfig.pigment(),unlocked(stack,PIGMENT_UNLOCKED,s),s.balance());}
    static String glowDisplay(ItemStack stack){var s=glow(stack);return resourceBalance(stack,V4BookConfig.glow(),glowUnlocked(stack,s),s.balance());}
    private static final String LEGACY_PIGMENT="cartograph_v4_pigment";
    private static final String PIGMENT="cartograph_v4_pigment_tenths",COLORED="cartograph_v4_colored_chunks";
    public static MapBookInk.State pigment(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        // Alpha9 prototype had a permanent flag. Preserve already colored
        // coverage and convert one pigment input to its finite allowance.
        if(!tag.contains(PIGMENT)&&tag.getBoolean(LEGACY_PIGMENT)){
            var survey=ink(stack);
            return new MapBookInk.State(Math.max(0,MapBookInk.SAC_TENTHS-survey.drawnChunks()),survey.inked());
        }
        return new MapBookInk.State(tag.getInt(PIGMENT),tag.getLongArray(COLORED));
    }
    private static void savePigment(ItemStack stack,MapBookInk.State state){
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{
            t.putInt(PIGMENT,state.balance());t.putLongArray(COLORED,state.inked());t.remove(LEGACY_PIGMENT);t.putBoolean(PIGMENT_UNLOCKED,true);
        });
    }
    static boolean canRefillPigment(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;
        var state=pigment(stack);return V4BookConfig.pigment().canRefill(state.balance(),unlocked(stack,PIGMENT_UNLOCKED,state));
    }
    static boolean addPigment(ItemStack stack){
        if(!canRefillPigment(stack))return false;
        var before=pigment(stack);var after=MapBookInk.refill(before,V4BookConfig.pigment(),unlocked(stack,PIGMENT_UNLOCKED,before));
        if(after==before)return false;
        savePigment(stack,after);return true;
    }
    static boolean colorSurveyed(ItemStack stack){
        var before=pigment(stack);var after=com.wanstu.cartograph.v4.MapBookPigment.color(before,ink(stack),pages(stack),V4BookConfig.pigment(),unlocked(stack,PIGMENT_UNLOCKED,before));
        if(after==before)return false;
        savePigment(stack,after);return true;
    }
    static long colorMask(ItemStack stack,int page){
        return com.wanstu.cartograph.v4.MapBookPigment.visibleColor(pigment(stack),ink(stack),page);
    }
    private static final String GLOW="cartograph_v4_glow_tenths",GLOW_MARKERS="cartograph_v4_glow_markers";
    public static com.wanstu.cartograph.v4.MapBookGlow.State glow(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var ids=new java.util.HashSet<java.util.UUID>();var list=tag.getLongArray(GLOW_MARKERS);
        for(int i=0;i+1<list.length&&ids.size()<com.wanstu.cartograph.v4.MapBookGlow.MAX_MARKERS;i+=2)
            ids.add(new java.util.UUID(list[i],list[i+1]));
        return new com.wanstu.cartograph.v4.MapBookGlow.State(tag.getInt(GLOW),ids);
    }
    private static void saveGlow(ItemStack stack,com.wanstu.cartograph.v4.MapBookGlow.State state){
        long[] ids=new long[state.markers().size()*2];int i=0;
        for(var id:state.markers().stream().sorted().toList()){ids[i++]=id.getMostSignificantBits();ids[i++]=id.getLeastSignificantBits();}
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{t.putInt(GLOW,state.balance());t.putLongArray(GLOW_MARKERS,ids);t.putBoolean(GLOW_UNLOCKED,true);});
    }
    static boolean canRefillGlow(ItemStack stack){
        if(stack.isEmpty())return false;
        var state=glow(stack);return V4BookConfig.glow().canRefill(state.balance(),glowUnlocked(stack,state));
    }
    static boolean refillGlow(ItemStack stack){
        if(!canRefillGlow(stack))return false;
        var before=glow(stack);var after=com.wanstu.cartograph.v4.MapBookGlow.refill(before,V4BookConfig.glow(),glowUnlocked(stack,before));
        if(after==before)return false;saveGlow(stack,after);return true;
    }
    static boolean upgradeGlow(ItemStack stack,com.wanstu.cartograph.v4.MarkerStore.Marker marker){
        if(!stack.is(MapBookRegistry.MAP_BOOK.get())||!hasOrigin(stack))return false;
        int page=MapBookPageLayout.pageAt(originPageX(stack),originPageZ(stack),pages(stack),marker.x(),marker.z());
        if(page<0)return false;
        boolean surveyed=com.wanstu.cartograph.v4.MapBookGlow.surveyed(MapBookPageLayout.bounds(originPageX(stack),originPageZ(stack),page),ink(stack).pageMask(page),marker.x(),marker.z());
        var before=glow(stack);var after=com.wanstu.cartograph.v4.MapBookGlow.upgrade(before,marker.id(),surveyed,V4BookConfig.glow(),glowUnlocked(stack,before));
        if(after==before)return false;
        saveGlow(stack,after);return true;
    }
    private static final String COMPASS="cartograph_v4_compass";
    public static boolean hasCompass(ItemStack stack){
        return !stack.isEmpty()&&stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().contains(COMPASS,10);
    }
    static boolean installCompass(ItemStack book,ItemStack compass,net.minecraft.core.HolderLookup.Provider registries){
        if(!book.is(MapBookRegistry.MAP_BOOK.get())||book.getCount()!=1||hasCompass(book)||!compass.is(net.minecraft.world.item.Items.COMPASS))return false;
        var data=compass.copyWithCount(1).save(registries);
        CustomData.update(DataComponents.CUSTOM_DATA,book,t->t.put(COMPASS,data));
        return true;
    }
    static ItemStack installedCompass(ItemStack book,net.minecraft.core.HolderLookup.Provider registries){
        if(!hasCompass(book))return ItemStack.EMPTY;
        var data=book.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getCompound(COMPASS);
        return ItemStack.parse(registries,data).filter(s->s.is(net.minecraft.world.item.Items.COMPASS)&&s.getCount()==1).orElse(ItemStack.EMPTY);
    }
    static void clearCompass(ItemStack book){
        CustomData.update(DataComponents.CUSTOM_DATA,book,t->t.remove(COMPASS));
    }
    private static final String PAGES="cartograph_v4_pages";
    private static final String DIMENSION="cartograph_v4_dimension";
    private static final String ORIGIN_SET="cartograph_v4_origin_set";
    private static final String ORIGIN_X="cartograph_v4_origin_page_x";
    private static final String ORIGIN_Z="cartograph_v4_origin_page_z";
    private MapBookData(){}
    public static MapBookInk.State ink(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return new MapBookInk.State(tag.getInt(INK),tag.getLongArray(INKED));
    }
    static boolean reveal(ItemStack stack,int page,long observed){
        var before=ink(stack);var after=MapBookInk.reveal(before,page,pages(stack),observed,V4BookConfig.ink(),unlocked(stack,INK_UNLOCKED,before));
        if(after==before)return false;
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{
            t.putInt(INK,after.balance());t.putLongArray(INKED,after.inked());t.putBoolean(INK_UNLOCKED,true);
        });
        return true;
    }
    public static boolean refillInk(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;
        var before=ink(stack);var after=MapBookInk.refill(before,V4BookConfig.ink(),unlocked(stack,INK_UNLOCKED,before));
        if(after==before)return false;
        // Only the refill balance is written. Existing origin, pages, and
        // all other vanilla/mod data remain intact.
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{t.putInt(INK,after.balance());t.putBoolean(INK_UNLOCKED,true);});
        return true;
    }
    public static boolean canRefillInk(ItemStack stack){
        if(stack==null||stack.isEmpty())return false;
        var state=ink(stack);return V4BookConfig.ink().canRefill(state.balance(),unlocked(stack,INK_UNLOCKED,state));
    }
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
