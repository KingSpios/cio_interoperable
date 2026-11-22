package com.cio.createinteroperable.cee.display;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.simibubi.create.content.trains.display.FlapDisplaySection;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Display Link source for CEE's Frequency Meter: the measured frequency as a bare number (to two
 * decimals, as the meter's own goggle readout), leaving any "Hz" to the suffix label.
 */
public class CeeFrequencyDisplaySource extends AffixedLineDisplaySource {
    @Override
    protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
        if (!(context.getSourceBlockEntity() instanceof CeeFrequencyReading meter)) {
            return Component.literal("0");
        }
        return CreateLang.number(Math.round(meter.cio$frequency() * 100f) / 100.0).component();
    }

    @Override
    protected String getTranslationKey() {
        return "cee_frequency";
    }

    /** A numeric source's flap-display layout, as Create's NumericSingleLineDisplaySource. */
    @Override
    protected String getFlapDisplayLayoutName(DisplayLinkContext context) {
        return "Number";
    }

    @Override
    protected FlapDisplaySection createSectionForValue(DisplayLinkContext context, int size) {
        return new FlapDisplaySection(size * FlapDisplaySection.MONOSPACE, "numeric", false, false);
    }
}
