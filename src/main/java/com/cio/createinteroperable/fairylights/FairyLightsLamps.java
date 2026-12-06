package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.grid.GridStandard;

/**
 * The lamp of a Fairy Lights hanging-lights string as a grid load, the same on both grids.
 *
 * <p><b>Rating S1</b> (user, 2026-11-24): every lamp is rated for the full line voltage. In a
 * parallel string each lamp gets that voltage; in a series string the lamps share it, so a
 * series string is dim unless fed many times the rating. One lamp = {@link #WATTS} at its rated
 * voltage, about Power Grid's own String Light (4608 ohm per item at 120 V, ~3 W).</p>
 *
 * <p>Rated voltage follows the Grid Standard: Electro Energetics at 300 V x {@code ceeFactor()}
 * (300 V shipped), Power Grid at 120 V x {@code scale()} (120 V shipped); 240 V on both under
 * V24_240.</p>
 */
public final class FairyLightsLamps {
    /** One lamp's power at its rated voltage. */
    public static final double WATTS = 3.0;
    /** A string lights while its lamps get at least this share of their rated voltage. */
    public static final double LIT_FRACTION = 0.6;
    /** Above this share of the rated voltage, held for {@link #BURN_TICKS}, the string burns out. */
    public static final double BURN_FRACTION = GridStandard.MAINS_MAX_FACTOR;
    public static final int BURN_TICKS = 40;

    private FairyLightsLamps() {
    }

    /** Electro Energetics' rated lamp voltage. */
    public static double ceeRatedVolts() {
        return GridStandard.CEE_BULB_NATIVE_VOLTS * GridStandard.ceeFactor();
    }

    /** Power Grid's rated lamp voltage. */
    public static double pgRatedVolts() {
        return GridStandard.mains(GridStandard.BASE_MAINS);
    }

    /** One lamp's resistance for a rated voltage. */
    public static double resistance(double ratedVolts) {
        return ratedVolts * ratedVolts / WATTS;
    }
}
