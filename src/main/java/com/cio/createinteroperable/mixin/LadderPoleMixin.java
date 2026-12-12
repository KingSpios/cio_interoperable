package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.pole.UtilityPoleBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LadderBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Any ladder (vanilla's and every mod ladder built on {@link LadderBlock}) hangs on a
 * Utility Pole's side faces: the pole is a fence post, whose sides aren't sturdy, so
 * vanilla would refuse it. The pole shows its tall bracket behind the ladder
 * ({@code UtilityPoleMounts.isLadder}).
 */
@Mixin(LadderBlock.class)
public abstract class LadderPoleMixin {
    @Inject(method = "canAttachTo", at = @At("HEAD"), cancellable = true)
    private void cio$attachToUtilityPole(BlockGetter level, BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (direction.getAxis().isHorizontal() && level.getBlockState(pos).getBlock() instanceof UtilityPoleBlock<?>) {
            cir.setReturnValue(true);
        }
    }
}
