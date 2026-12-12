package com.cio.createinteroperable.urbandecor;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

/**
 * Helpers shared by the powered Urban Decor furnaces (oven, microwave, stove).
 */
public final class UrbanFurnaces {
    private UrbanFurnaces() {
    }

    /**
     * Whether the furnace has something it could cook right now: an input with a
     * recipe, and room for the result. This is what a powered appliance draws power
     * for, so it must never depend on whether it is powered (the grid would see its
     * own supply change its demand).
     *
     * @param smelting the furnace's recipe type: smelting (microwave, stove) or smoking (oven)
     */
    public static boolean hasWork(Level level, AbstractFurnaceBlockEntity furnace, boolean smelting) {
        ItemStack input = furnace.getItem(0);
        ItemStack output = furnace.getItem(2);
        if (input.isEmpty() || !output.isEmpty() && output.getCount() >= output.getMaxStackSize()) {
            return false;
        }
        SingleRecipeInput recipeInput = new SingleRecipeInput(input);
        return smelting
                ? level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, recipeInput, level).isPresent()
                : level.getRecipeManager().getRecipeFor(RecipeType.SMOKING, recipeInput, level).isPresent();
    }
}
