package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Shapeless atlas + glow ink sac; vanilla crafting consumes the input sac. */
public final class MapBookGlowRecipe extends CustomRecipe {
    public static final RecipeSerializer<MapBookGlowRecipe> SERIALIZER=new SimpleCraftingRecipeSerializer<>(MapBookGlowRecipe::new);
    public MapBookGlowRecipe(CraftingBookCategory category){super(category);}
    private ItemStack book(CraftingInput input){
        ItemStack book=ItemStack.EMPTY;int sacs=0;
        for(int i=0;i<input.size();i++){
            var stack=input.getItem(i);if(stack.isEmpty())continue;
            if(stack.is(MapBookRegistry.MAP_BOOK.get())){
                if(!book.isEmpty()||!MapBookData.canRefillGlow(stack))return ItemStack.EMPTY;
                book=stack;
            }else if(stack.is(Items.GLOW_INK_SAC)){if(++sacs>1)return ItemStack.EMPTY;}
            else return ItemStack.EMPTY;
        }
        return sacs==1?book:ItemStack.EMPTY;
    }
    @Override public boolean matches(CraftingInput input,Level level){return !book(input).isEmpty();}
    @Override public ItemStack assemble(CraftingInput input,HolderLookup.Provider registries){
        var source=book(input);if(source.isEmpty())return ItemStack.EMPTY;
        var result=source.copy();result.setCount(1);
        return MapBookData.refillGlow(result)?result:ItemStack.EMPTY;
    }
    @Override public boolean canCraftInDimensions(int width,int height){return width*height>=2;}
    @Override public ItemStack getResultItem(HolderLookup.Provider registries){
        var result=MapBookRegistry.MAP_BOOK.get().getDefaultInstance();
        MapBookData.refillGlow(result);return result;
    }
    @Override public NonNullList<Ingredient> getIngredients(){
        return NonNullList.of(Ingredient.EMPTY,Ingredient.of(MapBookRegistry.MAP_BOOK.get()),Ingredient.of(Items.GLOW_INK_SAC));
    }
    @Override public RecipeSerializer<?> getSerializer(){return SERIALIZER;}
}
