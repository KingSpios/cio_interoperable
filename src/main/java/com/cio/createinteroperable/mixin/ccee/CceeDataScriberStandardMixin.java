package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Grid standard on the addon's data scriber: fold 105 V / recover 110 V, knee 100 V (its 50 W work
 * load is left alone); see {@link CceeComputerStandardMixin}.
 */
@Mixin(targets = "com.newclear.ccceaddon.device.CEEDataScriberDevice", remap = false)
abstract class CceeDataScriberStandardMixin {

    @ModifyConstant(method = "preTick", constant = {@Constant(doubleValue = 105.0), @Constant(doubleValue = 110.0)}, require = 0)
    private double cio$foldRecover(double volts) {
        return GridStandard.mains(volts);
    }

    @ModifyConstant(method = "loadResistance", constant = @Constant(doubleValue = 100.0), require = 0)
    private double cio$knee(double volts) {
        return GridStandard.mains(volts);
    }
}
