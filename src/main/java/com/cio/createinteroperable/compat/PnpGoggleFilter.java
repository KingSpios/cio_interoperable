package com.cio.createinteroperable.compat;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.List;

/**
 * Takes Pipes n Physics' fluid-physics lines (density, viscosity, the fluid weight worked out from them) out of a
 * goggle readout. Players building heating and air conditioning don't need them, and on CIO's gases they only
 * confuse; everything else Pipes n Physics shows (flow, pressure, lift, why there is no flow) stays. Called by
 * {@code mixin.pnpgoggles.GoggleOverlayHidePnpPhysicsMixin}, only with Pipes n Physics installed.
 */
public final class PnpGoggleFilter {
    private static final String[] HIDDEN = {
            "pipesnphysics.gui.goggles.density",
            "pipesnphysics.gui.goggles.visc",
            "pipesnphysics.gui.goggles.fluid_weight",
    };

    private PnpGoggleFilter() {
    }

    /** Removes every line of {@code tooltip} that carries one of the hidden keys. */
    public static void strip(List<?> tooltip) {
        tooltip.removeIf(line -> line instanceof Component c && hidden(c, 0));
    }

    private static boolean hidden(Component component, int depth) {
        if (depth > 8) {
            return false;
        }
        if (component.getContents() instanceof TranslatableContents t) {
            for (String key : HIDDEN) {
                if (t.getKey().startsWith(key)) {
                    return true;
                }
            }
            for (Object arg : t.getArgs()) {
                if (arg instanceof Component inner && hidden(inner, depth + 1)) {
                    return true;
                }
            }
        }
        for (Component sibling : component.getSiblings()) {
            if (hidden(sibling, depth + 1)) {
                return true;
            }
        }
        return false;
    }
}
