package com.cio.createinteroperable.mixin.powergrid;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.base.SurfaceElectricBlock;
import org.patryk3211.powergrid.electricity.resistor.ResistorBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wall-mounted Power Resistors stand upright, the way one hangs on a Utility
 * Pole's block mount. Power Grid draws a wall resistor either way round
 * ({@code axis_along_first=false} is the upright one) but picks by where the
 * player looks, and looking straight at the wall gives the lying one; a wrench
 * can't turn it after. Floor and ceiling placement, and the Creative Resistor
 * (same base class), are left as Power Grid has them.
 *
 * <p>String-targeted: Power Grid is a soft dependency.</p>
 */
@Mixin(targets = "org.patryk3211.powergrid.electricity.resistor.AbstractResistorBlock")
public abstract class ResistorPlacementMixin {
    @Inject(method = "getStateForPlacement(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"), cancellable = true)
    private void createinteroperable$upright(BlockPlaceContext context, CallbackInfoReturnable<BlockState> cir) {
        BlockState state = cir.getReturnValue();
        if ((Object) this instanceof ResistorBlock && state != null
                && state.getValue(SurfaceElectricBlock.FACING).getAxis().isHorizontal()) {
            cir.setReturnValue(state.setValue(SurfaceElectricBlock.ALONG_FIRST_AXIS, false));
        }
    }
}
