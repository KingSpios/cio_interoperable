package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.display.CeeTransformerVoltages;
import com.george_vi.electroenergetics.content.transmission_distribution.transformer.TransformerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets the CEE transformer Display Link source read the Transformer's protected voltages. */
@Mixin(value = TransformerBlockEntity.class, remap = false)
public abstract class TransformerReadingMixin implements CeeTransformerVoltages {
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
