package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.grid.GridStandard;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Re-rates CEE's Bulb for the configured {@link GridStandard}. CEE is natively a 300 V world, so the
 * bulb's ratings move by {@link GridStandard#ceeFactor()} (x0.4 at 12/120, x0.8 at 24/240, x1 at 30/300).
 * Read from the decompiled {@code BulbDevice} (identical in CEE 1.1.1 and 1.1.4):
 * <ul>
 *   <li>{@code preTick}: one resistor of {@code bulbResistance} (CEE server config) across nodes 0-1;</li>
 *   <li>{@code postTick}: light level {@code round(V / 19)} capped at 15 ({@code getLightLevel}), eased
 *       brightness from {@code min(1, V / 500)}, filament heat {@code V^2 / bulbResistance}, burnt at 2900.</li>
 * </ul>
 * The thresholds 19 V and 500 V move by the factor, and the rated resistance (both the real resistor and
 * the one the heat formula divides by) by its square, so the bulb draws its shipped wattage and burns at
 * the same multiple of its new optimum. The bulb reads the real voltage.
 */
@Mixin(targets = "com.george_vi.electroenergetics.content.bulb.BulbDevice")
public abstract class BulbDeviceStandardMixin {

    @ModifyArg(method = "preTick",
            at = @At(value = "INVOKE",
                    target = "Lcom/george_vi/electroenergetics/simulation/BridgeCollector$Builder;resistor(IID)Lcom/george_vi/electroenergetics/simulation/BridgeCollector$Builder;"),
            index = 2)
    private double createinteroperable$ratedResistance(double resistance) {
        double k = GridStandard.ceeFactor();
        return resistance * k * k;
    }

    @ModifyExpressionValue(method = "postTick", at = @At(value = "INVOKE", target = "Ljava/lang/Double;doubleValue()D"), require = 0)
    private double createinteroperable$ratedHeatResistance(double resistance) {
        double k = GridStandard.ceeFactor();
        return resistance * k * k;
    }

    @ModifyConstant(method = "postTick", constant = @Constant(doubleValue = 500.0), require = 0)
    private double createinteroperable$brightnessSpan(double volts) {
        return volts * GridStandard.ceeFactor();
    }

    @ModifyConstant(method = "getLightLevel", constant = @Constant(doubleValue = 19.0), require = 0)
    private double createinteroperable$voltsPerLevel(double volts) {
        return volts * GridStandard.ceeFactor();
    }
}
