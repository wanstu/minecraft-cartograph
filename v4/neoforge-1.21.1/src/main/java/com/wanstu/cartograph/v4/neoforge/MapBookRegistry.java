package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class MapBookRegistry {
    public static final String MOD_ID="cartograph_v4_dev";
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(Registries.ITEM,MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS=DeferredRegister.create(Registries.RECIPE_SERIALIZER,MOD_ID);
    public static final DeferredHolder<Item,MapBookItem> MAP_BOOK=ITEMS.register("map_book",()->new MapBookItem(new Item.Properties()));
    public static final DeferredHolder<RecipeSerializer<?>,RecipeSerializer<MapBookExpandRecipe>> MAP_BOOK_EXPAND=
        SERIALIZERS.register("map_book_expand",()->MapBookExpandRecipe.SERIALIZER);
    public static final DeferredHolder<RecipeSerializer<?>,RecipeSerializer<MapBookInkRecipe>> MAP_BOOK_INK=
        SERIALIZERS.register("map_book_ink",()->MapBookInkRecipe.SERIALIZER);
    public static final DeferredHolder<RecipeSerializer<?>,RecipeSerializer<MapBookPigmentRecipe>> MAP_BOOK_PIGMENT=
        SERIALIZERS.register("map_book_pigment",()->MapBookPigmentRecipe.SERIALIZER);
    public static final DeferredHolder<RecipeSerializer<?>,RecipeSerializer<MapBookGlowRecipe>> MAP_BOOK_GLOW=
        SERIALIZERS.register("map_book_glow",()->MapBookGlowRecipe.SERIALIZER);
    private MapBookRegistry(){}
    public static void register(IEventBus modBus){
        ITEMS.register(modBus);SERIALIZERS.register(modBus);modBus.addListener(MapBookRegistry::addCreative);
    }
    private static void addCreative(BuildCreativeModeTabContentsEvent event){
        if(event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES))event.accept(MAP_BOOK.get());
    }
}
