package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Grid standard on the addon's speaker, built for full output at 300 V: its curve moves so full output
 * lands on the mains centre ({@link GridStandard#cceeSpeaker}). {@code voltageFactor} = (V - 60) / 240;
 * {@code preTick} starts at 60 V, folds below 58 V and recovers at 60 V; {@code loadResistance} knee
 * 56 V. The block entity's power gate (60 V on, 50 V off) is in {@link CceeSpeakerGateStandardMixin}.
 * See {@link CceeComputerStandardMixin}.
 */
@Mixin(targets = "com.newclear.ccceaddon.device.CEESpeakerDevice", remap = false)
abstract class CceeSpeakerStandardMixin {

    @ModifyConstant(method = "voltageFactor", constant = {@Constant(doubleValue = 60.0), @Constant(doubleValue = 240.0)}, require = 0)
    private static double cio$curve(double volts) {
        return GridStandard.cceeSpeaker(volts);
    }

    @ModifyConstant(method = "preTick", constant = {@Constant(doubleValue = 60.0), @Constant(doubleValue = 58.0)}, require = 0)
    private double cio$foldRecover(double volts) {
        return GridStandard.cceeSpeaker(volts);
    }

    @ModifyConstant(method = "loadResistance", constant = @Constant(doubleValue = 56.0), require = 0)
    private double cio$knee(double volts) {
        return GridStandard.cceeSpeaker(volts);
    }
}
