package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.pole.PoleAppliance;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A C:EE addon device standing against a Utility Pole runs on the pole's streetlighting feed:
 * the supply voltage it reads in {@code postTick} is the feed's while that is live ({@link PoleAppliance}).
 */
@Mixin(targets = "com.newclear.ccceaddon.device.CEEComputerDevice", remap = false)
abstract class PoleCEEComputerDeviceFeedMixin {
    @Shadow
    protected Level level;

    @Shadow
    public abstract double getLoadWatts();

    @Redirect(method = "postTick", at = @At(value = "INVOKE",
            target = "Lcom/george_vi/electroenergetics/simulation/SimulationResults;getVoltageAt(Lnet/minecraft/core/BlockPos;II)D",
            ordinal = 0), require = 0)
    private double cio$poleFeed(SimulationResults results, BlockPos pos, int a, int b) {
        double own = results.getVoltageAt(pos, a, b);
        return PoleAppliance.volts(level, pos, own, getLoadWatts());
    }
}
