package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Grid standard on the addon's monitor: fold 100 V / recover 106 V, knee 95 V; see {@link CceeComputerStandardMixin}. */
@Mixin(targets = "com.newclear.ccceaddon.device.CEEMonitorDevice", remap = false)
abstract class CceeMonitorStandardMixin {

    @ModifyConstant(method = "preTick", constant = {@Constant(doubleValue = 100.0), @Constant(doubleValue = 106.0)}, require = 0)
    private double cio$foldRecover(double volts) {
        return GridStandard.mains(volts);
    }

    @ModifyConstant(method = "loadResistance", constant = @Constant(doubleValue = 95.0), require = 0)
    private double cio$knee(double volts) {
        return GridStandard.mains(volts);
    }
}
