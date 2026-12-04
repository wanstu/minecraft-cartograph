package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Shapeless book + empty vanilla map -> the same book with one additional 128x128 page. */
public final class MapBookExpandRecipe extends CustomRecipe {
    public static final RecipeSerializer<MapBookExpandRecipe> SERIALIZER=new SimpleCraftingRecipeSerializer<>(MapBookExpandRecipe::new);
    public MapBookExpandRecipe(CraftingBookCategory category){super(category);}
    @Override public boolean matches(CraftingInput input,Level level){
        int books=0,maps=0;
        for(int i=0;i<input.size();i++){
            ItemStack stack=input.getItem(i);
            if(stack.isEmpty())continue;
            if(stack.is(MapBookRegistry.MAP_BOOK.get())){if(++books>1||MapBookData.pages(stack)>=com.wanstu.cartograph.v4.MapBookPageLayout.MAX_PAGES)return false;}
            else if(stack.is(Items.MAP)){if(++maps>1)return false;}
            else return false;
        }
        return books==1&&maps==1;
    }
    @Override public ItemStack assemble(CraftingInput input,HolderLookup.Provider registries){
        for(int i=0;i<input.size();i++){
            ItemStack stack=input.getItem(i);
            if(stack.is(MapBookRegistry.MAP_BOOK.get())){
                ItemStack result=stack.copy();result.setCount(1);return MapBookData.addPage(result)?result:ItemStack.EMPTY;
            }
        }
        return ItemStack.EMPTY;
    }
    @Override public boolean canCraftInDimensions(int width,int height){return width*height>=2;}
    @Override public ItemStack getResultItem(HolderLookup.Provider registries){
        ItemStack result=MapBookRegistry.MAP_BOOK.get().getDefaultInstance();MapBookData.addPage(result);return result;
    }
    @Override public NonNullList<Ingredient> getIngredients(){
        return NonNullList.of(Ingredient.EMPTY,Ingredient.of(MapBookRegistry.MAP_BOOK.get()),Ingredient.of(Items.MAP));
    }
    @Override public RecipeSerializer<?> getSerializer(){return SERIALIZER;}
}
