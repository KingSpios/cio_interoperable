package com.cio.createinteroperable.api;

import com.cio.createinteroperable.grid.GridStandard;

/**
 * Device voltages under CIO's Grid Standard startup option (x1 / x2 / x2.5 of the shipped 120 V
 * mains). Read once at startup; safe in static initialisers.
 */
public final class GridStandardApi {
    private GridStandardApi() {
    }

    /** A voltage given for 120 V mains, moved to the chosen standard. */
    public static double mains(double at120) {
        return GridStandard.mains(at120);
    }

    /** A device's shipped maximum voltage, moved to the chosen standard. */
    public static double mainsMax(double shipped) {
        return GridStandard.mainsMax(shipped);
    }
}
