package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.Lang;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Item tooltips of the HVAC blocks (short line, details behind Shift, see {@link CIOTooltips}). */
public final class AirconTooltips {
    private AirconTooltips() {
    }

    /** Both grids' Aircon Motor. */
    public static void motor(List<Component> tooltip) {
        CIOTooltips.summary(tooltip, Lang.component("aircon.motor.item.short"));
        CIOTooltips.details(tooltip,
                Lang.component("aircon.motor.item.ports"),
                Lang.component("aircon.motor.item.line", AirconLine.MAX_MOTORS, AirconLine.MAX_INVERTERS),
                Lang.component("aircon.motor.item.stack", AirconLine.MAX_LAYERS),
                Lang.component("aircon.motor.item.power", AirconMotorUnit.MAX_WATTS, AirconLine.MAX_MOTORS * AirconMotorUnit.MAX_WATTS / 1000),
                Lang.component("aircon.motor.item.outdoor"),
                Lang.component("aircon.motor.item.voltage"));
    }
}
