package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Grid standard on the addon's signal port: a fixed 2420 ohm feed load, i.e. 5 W at 110 V. Its
 * rating moves with the standard, so it still draws 5 W at its new activation voltage
 * (2420 x factor^2); see {@link CceeComputerStandardMixin}.
 */
@Mixin(targets = "com.newclear.ccceaddon.device.CEESignalPortDevice", remap = false)
abstract class CceeSignalPortStandardMixin {

    @ModifyConstant(method = "preTick", constant = @Constant(doubleValue = 2420.0), require = 0)
    private double cio$rating(double ohms) {
        double k = GridStandard.current().scale();
        return ohms * k * k;
    }
}
