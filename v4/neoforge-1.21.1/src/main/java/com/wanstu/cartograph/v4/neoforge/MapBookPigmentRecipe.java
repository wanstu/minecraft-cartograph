package com.wanstu.cartograph.v4.neoforge;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Shapeless atlas + red, green and blue dyes; one permanent color upgrade. */
public final class MapBookPigmentRecipe extends CustomRecipe {
    public static final RecipeSerializer<MapBookPigmentRecipe> SERIALIZER=new SimpleCraftingRecipeSerializer<>(MapBookPigmentRecipe::new);
    public MapBookPigmentRecipe(CraftingBookCategory category){super(category);}
    private ItemStack book(CraftingInput input){
        ItemStack book=ItemStack.EMPTY;int colors=0;
        for(int i=0;i<input.size();i++){
            var stack=input.getItem(i);if(stack.isEmpty())continue;
            if(stack.is(MapBookRegistry.MAP_BOOK.get())){
                if(!book.isEmpty()||MapBookData.colored(stack))return ItemStack.EMPTY;
                book=stack;continue;
            }
            int bit=stack.is(Items.RED_DYE)?1:stack.is(Items.GREEN_DYE)?2:stack.is(Items.BLUE_DYE)?4:0;
            if(bit==0||(colors&bit)!=0)return ItemStack.EMPTY;
            colors|=bit;
        }
        return colors==7?book:ItemStack.EMPTY;
    }
    @Override public boolean matches(CraftingInput input,Level level){return !book(input).isEmpty();}
    @Override public ItemStack assemble(CraftingInput input,HolderLookup.Provider registries){
        var source=book(input);if(source.isEmpty())return ItemStack.EMPTY;
        var result=source.copy();result.setCount(1);
        return MapBookData.addPigment(result)?result:ItemStack.EMPTY;
    }
    @Override public boolean canCraftInDimensions(int width,int height){return width*height>=4;}
    @Override public ItemStack getResultItem(HolderLookup.Provider registries){
        var result=MapBookRegistry.MAP_BOOK.get().getDefaultInstance();
        MapBookData.addPigment(result);return result;
    }
    @Override public NonNullList<Ingredient> getIngredients(){
        return NonNullList.of(Ingredient.EMPTY,Ingredient.of(MapBookRegistry.MAP_BOOK.get()),Ingredient.of(Items.RED_DYE),Ingredient.of(Items.GREEN_DYE),Ingredient.of(Items.BLUE_DYE));
    }
    @Override public RecipeSerializer<?> getSerializer(){return SERIALIZER;}
}
