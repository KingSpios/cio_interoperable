package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.display.CeeRegulatorReading;
import com.george_vi.electroenergetics.content.transmission_distribution.voltage_regulator.VoltageRegulatorBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Lets the CEE Voltage Regulator Display Link source read the regulator's protected readings
 * (fields verified with javap on CEE 1.21.1-1.1.1, file 8345582).
 */
@Mixin(value = VoltageRegulatorBlockEntity.class, remap = false)
public abstract class VoltageRegulatorReadingMixin implements CeeRegulatorReading {
    @Shadow
    protected double inputVoltage;
    @Shadow
    protected double outputVoltage;
    @Shadow
    protected double power;

    @Override
    public double cio$primaryVoltage() {
        return inputVoltage;
    }

    @Override
    public double cio$secondaryVoltage() {
        return outputVoltage;
    }

    @Override
    public double cio$power() {
        return power;
    }
}
