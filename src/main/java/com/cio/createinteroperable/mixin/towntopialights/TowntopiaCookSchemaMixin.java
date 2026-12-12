package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.TowntopiaCookbook;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Adds the extra dishes to the cook's settings: a recipe switch and a stock target each (a dish without a row has a stock
 * target of 0, which means "never make it"). The rows are built from one {@code List.of(array)} call in the static
 * initialiser.
 */
@Mixin(targets = "com.alex.test.village.villagers.cook.settings.CookSettingsSchema", remap = false)
public abstract class TowntopiaCookSchemaMixin {

    @WrapOperation(method = "<clinit>", at = @At(value = "INVOKE", target = "Ljava/util/List;of([Ljava/lang/Object;)Ljava/util/List;", ordinal = 0), require = 0)
    private static List<Object> cio$moreDishes(Object[] dishes, Operation<List<Object>> original) {
        return original.call((Object) TowntopiaCookbook.withDishes(dishes));
    }
}
