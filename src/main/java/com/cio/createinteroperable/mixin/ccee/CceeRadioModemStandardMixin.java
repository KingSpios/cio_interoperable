package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Grid standard on the addon's radio modem: its 110 V load-sizing floor; see {@link CceeComputerStandardMixin}. */
@Mixin(targets = "com.newclear.ccceaddon.device.CEERadioModemDevice", remap = false)
abstract class CceeRadioModemStandardMixin {

    @ModifyConstant(method = "loadResistance", constant = @Constant(doubleValue = 110.0), require = 0)
    private double cio$floor(double volts) {
        return GridStandard.mains(volts);
    }
}
