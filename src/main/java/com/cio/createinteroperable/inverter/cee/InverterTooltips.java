package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The item tooltip both inverter blocks show, so they read the same: what it does and its rating,
 * then, with Shift held, where its pins are, its input and output ranges, its controls and how it
 * protects itself. Lines are wrapped and {@code _highlighted_} the way Create's own item
 * descriptions are. Every number comes from {@link InverterDevice}, so the text can't drift from
 * the code.
 */
public final class InverterTooltips {
    private InverterTooltips() {
    }

    /** @param pinsKey the block's own pin-layout line ({@code inverter.item.pins} / {@code .pins_cee}) */
    static void appendItem(List<Component> tooltip, String pinsKey, double maxPower) {
        CIOTooltips.summary(tooltip, Lang.component("inverter.item.summary"));
        appendRating(tooltip, maxPower);
        CIOTooltips.details(tooltip,
                Lang.component(pinsKey),
                Lang.component("inverter.item.ranges",
                        Math.round(InverterDevice.MIN_DC), Math.round(InverterDevice.MAX_DC),
                        Math.round(InverterDevice.MIN_HZ), Math.round(InverterDevice.MAX_HZ)),
                Lang.component("inverter.item.grid"),
                Lang.component("inverter.item.controls"),
                Lang.component("inverter.item.protection",
                        String.format(java.util.Locale.ROOT, "%.2f", InverterCore.ratedAmps(maxPower)),
                        Math.round(ConverterProtection.LIMIT_PU * 100), Math.round(ConverterProtection.OVERLOAD_SECONDS)));
    }

    /** "Max Power: N kW", the rating in gold; also used by the CEE Rectifier. */
    public static void appendRating(List<Component> tooltip, double maxPower) {
        tooltip.add(Lang.component("inverter.item.rating",
                        Component.literal(String.valueOf(Math.round(maxPower / 1000))).withStyle(ChatFormatting.GOLD))
                .withStyle(ChatFormatting.GRAY));
    }

}
