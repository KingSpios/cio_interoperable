package com.cio.createinteroperable.api;

import com.cio.createinteroperable.CIOTooltips;
import net.minecraft.network.chat.Component;

import java.util.List;

/** CIO's item tooltip style: a short always-visible summary, everything else behind Shift. */
public final class TooltipsApi {
    private TooltipsApi() {
    }

    /** One or two always-shown sentences, wrapped like Create's tooltips. */
    public static void summary(List<Component> tooltip, Component text) {
        CIOTooltips.summary(tooltip, text);
    }

    /** Create's "Hold [Shift]" line, and while Shift is held, these lines. */
    public static void details(List<Component> tooltip, Component... lines) {
        CIOTooltips.details(tooltip, lines);
    }
}
