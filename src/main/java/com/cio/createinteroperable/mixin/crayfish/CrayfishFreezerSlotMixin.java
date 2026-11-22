package com.cio.createinteroperable.mixin.crayfish;

import com.cio.createinteroperable.appliance.ApplianceTransforms;
import com.mrcrayfish.furniture.refurbished.blockentity.FreezerBlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refurbished Furniture's freezer takes only what a freezer should hold: food, bottles,
 * potions and buckets of water ({@link ApplianceTransforms#freezerAccepts}), as Urban Decor's
 * does. Its menu's input is a plain vanilla {@link Slot}, which never asks the container, so the
 * check sits here, on slots of a freezer only; hoppers are {@link CrayfishFreezerInsertMixin}.
 */
@Mixin(Slot.class)
public abstract class CrayfishFreezerSlotMixin {
    @Shadow
    @Final
    public Container container;

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void cio$freezerOnly(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (container instanceof FreezerBlockEntity && !ApplianceTransforms.freezerAccepts(stack)) {
            cir.setReturnValue(false);
        }
    }
}
