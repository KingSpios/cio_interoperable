package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Grid standard on the addon speaker block entity's power gate (on at 60 V, off below 50 V); see {@link CceeSpeakerStandardMixin}. */
@Mixin(targets = "com.newclear.ccceaddon.block.entity.CEESpeakerBlockEntity", remap = false)
abstract class CceeSpeakerGateStandardMixin {

    @ModifyConstant(method = "updatePowerGate", constant = {@Constant(doubleValue = 60.0), @Constant(doubleValue = 50.0)}, require = 0)
    private double cio$gate(double volts) {
        return GridStandard.cceeSpeaker(volts);
    }
}
