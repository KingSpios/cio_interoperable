package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.Lang;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Shared bits of both Duct Heater blocks (no electrical-mod types). */
public final class DuctHeaters {
    private DuctHeaters() {
    }

    /** The item tooltip: a short line, the details behind Shift. */
    public static void itemTooltip(List<Component> tooltip) {
        CIOTooltips.summary(tooltip, Lang.component("aircon.duct_heater.item.short"));
        CIOTooltips.details(tooltip,
                Lang.component("aircon.duct_heater.item.place"),
                Lang.component("aircon.duct_heater.item.power", DuctHeaterCore.RATED_WATTS / 1000,
                        Math.round(DuctHeaterCore.RATED_HU), Math.round(HeatPump.RESISTIVE_WATTS_PER_HU)),
                Lang.component("aircon.duct_heater.item.feed", Math.round(AirconMotorUnit.FEED_LIMIT_AMPS),
                        Math.round(DuctHeaterCore.MIN_VOLTS), Math.round(DuctHeaterCore.MAX_VOLTS)));
    }
}
