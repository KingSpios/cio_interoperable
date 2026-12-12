package com.cio.createinteroperable.powerkit;

/**
 * How every Power Kit readout prints a pool's load: the % viewer plates, the
 * tier 4 control panel and the goggles. All of them, and the tier 1 needle,
 * show the real linear load ({@code getRailLoad}: watts / soft cap), so they
 * always agree. (0.1.160&ndash;0.1.196 drew them on a log scale; dropped at the
 * user's request.)
 */
public final class PowerKitReadout {
    private PowerKitReadout() {}

    /**
     * A {@code load} (fraction of the soft cap, {@code getRailLoad}) as the number every
     * % readout prints, without the sign: rounded, but "&lt;1" for a load too small to round
     * up to 1, so a lone bulb never reads as an idle rail.
     */
    public static String percent(float load) {
        int rounded = Math.round(load * 100f);
        return rounded == 0 && load > 0f ? "<1" : Integer.toString(rounded);
    }
}
