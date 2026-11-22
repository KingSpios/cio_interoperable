package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Grid standard ({@link GridStandard}) for the C:EE addon: its devices are built for 120 V and keep
 * their voltage thresholds as compiled-in constants. This family of mixins moves exactly those
 * literals by the standard's factor, method by method, so a computer needs 220 V to start under
 * 24/240 instead of 110 V. Devices still read the real supply (and report it to Lua); their
 * constant-power loads size themselves from it as before. Literal locations were mapped from the
 * decompiled addon jar 1.0.0+314b2cb; every injector is {@code require = 0}, so a changed addon
 * build only loses the standard, never crashes.
 *
 * <p>Computer device (and everything extending it: computer / memory modules, data hub, PSU input,
 * rack channels): start at 110 V ({@code isPowered}), brownout fold at 100 V and recovery at 106 V
 * ({@code preTick}), constant-power knee 95 V ({@code loadResistance}). Not touched: the 100 V signal
 * output limit ({@code postTick}, {@code setDrive}) and the 100 W base load.</p>
 */
@Mixin(targets = "com.newclear.ccceaddon.device.CEEComputerDevice", remap = false)
abstract class CceeComputerStandardMixin {

    @ModifyConstant(method = "isPowered", constant = @Constant(doubleValue = 110.0), require = 0)
    private double cio$activation(double volts) {
        return GridStandard.mains(volts);
    }

    @ModifyConstant(method = "preTick", constant = {@Constant(doubleValue = 100.0), @Constant(doubleValue = 106.0)}, require = 0)
    private double cio$foldRecover(double volts) {
        return GridStandard.mains(volts);
    }

    @ModifyConstant(method = "loadResistance", constant = @Constant(doubleValue = 95.0), require = 0)
    private double cio$knee(double volts) {
        return GridStandard.mains(volts);
    }
}
