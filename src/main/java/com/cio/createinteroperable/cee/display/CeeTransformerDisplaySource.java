package com.cio.createinteroperable.cee.display;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.createmod.catnip.lang.LangNumberFormat;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import com.cio.createinteroperable.cee.display.client.CeeTransformerDisplaySourceClient;

/**
 * Display Link source for a CEE transformer: the primary voltage, the secondary voltage, both as
 * {@code "primary / secondary"}, or the power, each raw (1,209) or practical (1.2k). Only the
 * numbers are sent, so the player adds "V", "W" or anything else with the link's suffix label.
 */
public class CeeTransformerDisplaySource extends AffixedLineDisplaySource {
    static final String CONFIG_MODE = "Mode";
    /** The selector's entries, in order; the index is what the link stores. */
    public static final String[] MODES = {"raw_primary", "raw_secondary", "raw_both",
            "practical_primary", "practical_secondary", "practical_both", "raw_power", "practical_power"};
    private static final int RAW_PRIMARY = 0, RAW_SECONDARY = 1,
            PRACTICAL_PRIMARY = 3, PRACTICAL_SECONDARY = 4, PRACTICAL_BOTH = 5, RAW_POWER = 6, PRACTICAL_POWER = 7;

    @Override
    protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
        CeeTransformerVoltages transformer = readings(context);
        if (transformer == null) {
            return Component.literal("0");
        }
        double primary = transformer.cio$primaryVoltage();
        double secondary = transformer.cio$secondaryVoltage();
        double power = transformer.cio$power();
        return Component.literal(switch (context.sourceConfig().getInt(CONFIG_MODE)) {
            case RAW_PRIMARY -> raw(primary);
            case RAW_SECONDARY -> raw(secondary);
            case RAW_POWER -> raw(power);
            case PRACTICAL_PRIMARY -> practical(primary);
            case PRACTICAL_SECONDARY -> practical(secondary);
            case PRACTICAL_POWER -> practical(power);
            case PRACTICAL_BOTH -> practical(primary) + " / " + practical(secondary);
            default -> raw(primary) + " / " + raw(secondary);
        });
    }

    /** The device to read, or null when the source block is not one (the line then shows 0). */
    protected CeeTransformerVoltages readings(DisplayLinkContext context) {
        return context.getSourceBlockEntity() instanceof CeeTransformerVoltages transformer ? transformer : null;
    }

    /** The whole number with digit grouping, one decimal at most: 1,209. */
    static String raw(double value) {
        return LangNumberFormat.format(Math.round(value * 10) / 10.0);
    }

    /** Scaled to k / M / G, one decimal at most: 1,209 is 1.2k and 1,200,200 is 1.2M. */
    static String practical(double value) {
        double magnitude = Math.abs(value);
        String suffix = "";
        if (magnitude >= 1e9) {
            suffix = "G";
            value /= 1e9;
        } else if (magnitude >= 1e6) {
            suffix = "M";
            value /= 1e6;
        } else if (magnitude >= 1e3) {
            suffix = "k";
            value /= 1e3;
        }
        double rounded = Math.round(value * 10) / 10.0;
        return (rounded == (long) rounded ? Long.toString((long) rounded) : Double.toString(rounded)) + suffix;
    }

    @Override
    protected String getTranslationKey() {
        return "cee_transformer_voltage";
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void initConfigurationWidgets(DisplayLinkContext context, ModularGuiLineBuilder builder,
                                         boolean isFirstLine) {
        super.initConfigurationWidgets(context, builder, isFirstLine);
        if (isFirstLine) {
            return;
        }
        CeeTransformerDisplaySourceClient.addModeInput(builder, CONFIG_MODE,
                "createinteroperable.display_source." + getTranslationKey() + ".");
    }
}
