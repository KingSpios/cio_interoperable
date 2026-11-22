package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.thermal.GasCollisions;
import com.simibubi.create.content.fluids.FluidReactions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create breaks a pipe block whenever two different fluids meet in it ({@code handlePipeFlowCollision}, called by
 * Create's own pipes and by Create: Pipes n Physics' engine alike). When steam, hot air or cold air is one of them,
 * {@link GasCollisions} vents the gas at that pipe instead and the pipe stays: an Aircon or steam line can never
 * destroy plumbing, whatever it is joined to.
 */
@Mixin(value = FluidReactions.class, remap = false)
public abstract class FluidReactionsGasMixin {
    @Inject(method = "handlePipeFlowCollision", at = @At("HEAD"), cancellable = true)
    private static void cio$gasesNeverBreakPipes(Level level, BlockPos pos, FluidStack fluid, FluidStack fluid2, CallbackInfo ci) {
        if (GasCollisions.handle(level, pos, fluid, fluid2)) {
            ci.cancel();
        }
    }
}
