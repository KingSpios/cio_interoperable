package com.cio.createinteroperable.mixin.crayfish;

import com.cio.createinteroperable.appliance.ApplianceTransforms;
import com.mrcrayfish.furniture.refurbished.blockentity.FreezerBlockEntity;
import com.mrcrayfish.furniture.refurbished.blockentity.ProcessingContainerBlockEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hoppers and pipes feeding Refurbished Furniture's freezer get the same rule as its menu
 * ({@link CrayfishFreezerSlotMixin}): only food, bottles, potions and buckets of water. The
 * freezer declares no {@code canPlaceItem} of its own; its processing superclass does.
 */
@Mixin(ProcessingContainerBlockEntity.class)
public abstract class CrayfishFreezerInsertMixin {

    @Inject(method = "canPlaceItem", at = @At("HEAD"), cancellable = true)
    private void cio$freezerOnly(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof FreezerBlockEntity && !ApplianceTransforms.freezerAccepts(stack)) {
            cir.setReturnValue(false);
        }
    }
}
