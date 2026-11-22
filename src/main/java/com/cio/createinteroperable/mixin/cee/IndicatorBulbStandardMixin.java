package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.grid.GridStandard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Re-rates CEE's Indicator Bulb for the configured {@link GridStandard}: natively full brightness at
 * 70 V ({@code postTick}: {@code min(70, |V|) / 70}, per side), on {@code indicatorBulbResistance}
 * resistors ({@code preTick}). Under a standard the 70 V moves by {@link GridStandard#ceeFactor()}
 * (28 V at 12/120, 56 V at 24/240, 70 V at 30/300) and the resistors by its square, so it draws its
 * shipped wattage at its new full-brightness voltage. Read from the decompiled CEE 1.1.4.
 */
@Mixin(targets = "com.george_vi.electroenergetics.content.indicator_bulb.IndicatorBulbDevice")
public abstract class IndicatorBulbStandardMixin {

    @ModifyArg(method = "preTick",
            at = @At(value = "INVOKE",
                    target = "Lcom/george_vi/electroenergetics/simulation/BridgeCollector$Builder;resistor(IID)Lcom/george_vi/electroenergetics/simulation/BridgeCollector$Builder;"),
            index = 2, require = 0)
    private double createinteroperable$ratedResistance(double resistance) {
        double k = GridStandard.ceeFactor();
        return resistance * k * k;
    }

    @ModifyConstant(method = "postTick", constant = @Constant(doubleValue = 70.0), require = 0)
    private double createinteroperable$fullBrightness(double volts) {
        return volts * GridStandard.ceeFactor();
    }
}
