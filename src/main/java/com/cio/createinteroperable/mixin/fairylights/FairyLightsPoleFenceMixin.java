package com.cio.createinteroperable.mixin.fairylights;

import com.cio.createinteroperable.pole.UtilityPoleBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fairy Lights strings (buntings, hanging lights, garlands, tinsel) tie to a Utility Pole as
 * they do to a fence. Every string item asks {@code ConnectionItem.isFence(state)}
 * ({@code isSolid() && is(#minecraft:fences)}) before tying its knot entity at the block's
 * centre, and the knot asks it again every 100 ticks to see whether it still holds
 * ({@code FenceFastenerEntity.survives}). The pole is a fence post but is kept out of
 * {@code #minecraft:fences} on purpose, so the answer is given here. Checked against
 * Fairy Lights 1.2.3 (lucalabs, decompiled in z_reference_mods).
 */
@Mixin(targets = "de.lucalabs.fairylights.main.items.ConnectionItem", remap = false)
public abstract class FairyLightsPoleFenceMixin {
    @Inject(method = "isFence", at = @At("HEAD"), cancellable = true, remap = false)
    private static void cio$poleIsFence(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof UtilityPoleBlock<?>) {
            cir.setReturnValue(true);
        }
    }
}
