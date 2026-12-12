package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.TowntopiaCookbook;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Adds the extra dishes to the cook's recipe list. {@code RECIPES} is built by one {@code List.of(array)} call in the
 * static initialiser, and {@code INGREDIENTS} / {@code DISHES} are derived from it right after, so both follow.
 */
@Mixin(targets = "com.alex.test.village.villagers.cook.behavior.CookActivity", remap = false)
public abstract class TowntopiaCookRecipesMixin {

    @WrapOperation(method = "<clinit>", at = @At(value = "INVOKE", target = "Ljava/util/List;of([Ljava/lang/Object;)Ljava/util/List;", ordinal = 0), require = 0)
    private static List<Object> cio$moreRecipes(Object[] recipes, Operation<List<Object>> original) {
        return original.call((Object) TowntopiaCookbook.withRecipes(recipes));
    }
}
