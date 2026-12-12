package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.display.CeeTransformerVoltages;
import com.george_vi.electroenergetics.content.transmission_distribution.transformer.TransformerCoreBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets the CEE transformer Display Link source read the Transformer Core's protected voltages. */
@Mixin(value = TransformerCoreBlockEntity.class, remap = false)
public abstract class TransformerCoreReadingMixin implements CeeTransformerVoltages {
    @Shadow
    protected double primaryVoltage;
    @Shadow
    protected double secondaryVoltage;
    @Shadow
    protected double power;

    @Override
    public double cio$primaryVoltage() {
        return primaryVoltage;
    }

    @Override
    public double cio$secondaryVoltage() {
        return secondaryVoltage;
    }

    @Override
    public double cio$power() {
        return power;
    }
}
