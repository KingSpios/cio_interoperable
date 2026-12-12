package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.pole.UtilityPoleBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A fence reaches over to a Utility Pole BASE that a wrench joined to it (its fence rails,
 * {@link UtilityPoleBlock#hasFenceRails}). {@code FenceBlock.getStateForPlacement} and
 * {@code updateShape} ask {@code connectsTo(neighbour, sturdy, direction)} with
 * {@code direction} pointing from the neighbour back to the fence, so the pole's rail on that
 * side decides (checked against the 1.21.1 sources). Fences that override {@code connectsTo}
 * without calling it here keep their own rule.
 */
@Mixin(FenceBlock.class)
public abstract class FenceRailsMixin {
    @Inject(method = "connectsTo", at = @At("HEAD"), cancellable = true)
    private void cio$joinPoleRails(BlockState state, boolean isSideSolid, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof UtilityPoleBlock<?> && UtilityPoleBlock.hasFenceRails(state, direction)) {
            cir.setReturnValue(true);
        }
    }
}
