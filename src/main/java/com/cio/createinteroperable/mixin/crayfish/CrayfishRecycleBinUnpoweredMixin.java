package com.cio.createinteroperable.mixin.crayfish;

import com.mrcrayfish.furniture.refurbished.blockentity.RecycleBinBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refurbished Furniture's recycle bin needs no power (user decision, 2026-11-14): it always
 * reads as powered, so it recycles with its switch on alone, its menu's power lamp is lit and no
 * "missing power" label shows. {@code canProcess} asks {@code isNodePowered()}, so this one
 * answer covers processing too. It has no {@code ApplianceLoads} row, so a Power Kit never bills it.
 */
@Mixin(RecycleBinBlockEntity.class)
public abstract class CrayfishRecycleBinUnpoweredMixin {

    @Inject(method = "isNodePowered", at = @At("HEAD"), cancellable = true)
    private void cio$alwaysPowered(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(true);
    }
}
