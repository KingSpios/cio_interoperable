package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.display.CeeFrequencyReading;
import com.george_vi.electroenergetics.content.frequency_meter.FrequencyMeterBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets the CEE Frequency Display Link source read the meter's package-private frequency. */
@Mixin(value = FrequencyMeterBlockEntity.class, remap = false)
public abstract class FrequencyMeterReadingMixin implements CeeFrequencyReading {
    @Shadow
    float frequency;

    @Override
    public float cio$frequency() {
        return frequency;
    }
}
