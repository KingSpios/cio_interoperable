package com.cio.createinteroperable.grid;

import com.cio.createinteroperable.CIOConfig;

/**
 * The world's voltage convention, picked by the startup config option
 * {@code gridStandard.standard} (OFF by default, which leaves every mod as shipped).
 *
 * <p>A standard only moves devices' <b>optimal voltages</b> (and the brownout / cut-off
 * thresholds that hang off them) by one factor, {@link #scale()}: ×1 for {@link #V12_120},
 * ×2 for {@link #V24_240}, ×2.5 for {@link #V300}. A device built for 6 V needs 12 V under
 * 24/240; one built for 120 V needs 240 V. Nothing else is rescaled: supplies are read as they
 * are, and the Power Kits are not affected at all.</p>
 * <ul>
 *   <li><b>Mains (120 / 240 / 300 V)</b>: telephones, Radio Telephone, Comms Relay (their old
 *       12-240 V window becomes the phone band around the mains centre); Power Grid's and CEE's
 *       bulbs; Streetlight, traffic / train signals, Letterino (cut-off 1.5× the centre); the
 *       C:EE addon's computers, monitors, speakers, modems, signal ports, data scribers; a new
 *       CEE Creative Battery.</li>
 *   <li><b>Low voltage (12 / 24 / 30 V)</b>: Power Grid's LV Light Bulb.</li>
 *   <li><b>Wide range (low centre to mains centre: 12-120 / 24-240 / 30-300 V)</b>: Microphone,
 *       with {@link #WIDE_UNDER_TOLERANCE} / {@link #WIDE_OVER_TOLERANCE} either side.</li>
 * </ul>
 *
 * <p>A STARTUP config: read once when the game starts, never synced, so server and
 * clients should carry the same value. No PG or CEE import, so both sides share it.
 * Static ratings may be initialised from it: the startup file loads in
 * {@code CIOConfig.register}, the first thing the mod constructor does.</p>
 */
public enum GridStandard {
    OFF(1.0),
    V12_120(1.0),
    V24_240(2.0),
    V300(2.5);

    /** Low-voltage and mains centres before scaling. */
    public static final double BASE_LOW = 12.0, BASE_MAINS = 120.0;

    /** CEE's Bulb reaches full brightness around this voltage as shipped (light level = V / 19, capped at 15). */
    public static final double CEE_BULB_NATIVE_VOLTS = 300.0;

    /** The C:EE addon's Speaker reaches full output at this supply as shipped. */
    public static final double CCEE_SPEAKER_NATIVE_VOLTS = 300.0;

    /** Under a standard, a mains lamp burns out / switches off above this multiple of its centre. */
    public static final double MAINS_MAX_FACTOR = 1.5;

    /** The narrow phone band (the original 12 V phone rating), as multiples of the centre. */
    public static final double BAND_POWERED = 0.875, BAND_OVERHEAT = 20.0 / 12.0, BAND_LIMIT = 2.0;

    /**
     * A wide-range device under a standard still runs this far outside its rated window:
     * down to 0.875x the low centre (21 V at 24/240) and up to 1.1x the mains centre (264 V).
     * OFF keeps the shipped 10.5-252 V for a 12-240 V rating.
     */
    public static final double WIDE_UNDER_TOLERANCE = 0.875, WIDE_OVER_TOLERANCE = 1.10;

    /** Shipped wide-range rating and its working limits (standard OFF). */
    public static final double SHIPPED_WIDE_MIN = 12.0, SHIPPED_WIDE_MAX = 240.0,
            SHIPPED_WIDE_POWERED = 10.5, SHIPPED_WIDE_LIMIT = 252.0;

    /** A PG bulb rated at or below this counts as a low-voltage bulb. */
    private static final float LOW_VOLTAGE_CEILING = 48f;

    private final double scale;

    GridStandard(double scale) {
        this.scale = scale;
    }

    public static GridStandard current() {
        try {
            return CIOConfig.GRID_STANDARD.get();
        } catch (RuntimeException e) {
            // Config not loaded (unit tests, very early class init): behave as shipped.
            return OFF;
        }
    }

    /** True for any standard but OFF. */
    public static boolean active() {
        return current() != OFF;
    }

    /** Factor every optimal voltage built around 12 / 120 V is multiplied by: 1, 1, 2 or 2.5. */
    public double scale() {
        return scale;
    }

    public double lowCentre() {
        return BASE_LOW * scale;
    }

    public double mainsCentre() {
        return BASE_MAINS * scale;
    }

    /** Any voltage designed on the 12 / 120 V base, moved by the standard (unchanged when OFF). */
    public static double scaled(double volts) {
        return volts * current().scale;
    }

    // ---- low-voltage side ----

    /** Nominal voltage of the low-voltage side: 12, 24 or 30 V. */
    public static double lowVolts() {
        return current().lowCentre();
    }

    /** A threshold designed around 12 V, moved onto the low-voltage centre. */
    public static double low(double at12) {
        return scaled(at12);
    }

    /** A wide-range low-voltage device's threshold: {@code shipped} when OFF, else {@code factor} × the low centre. */
    public static double lowBand(double shipped, double factor) {
        GridStandard s = current();
        return s == OFF ? shipped : factor * s.lowCentre();
    }

    /** The supply window a wide-range low-voltage device states: "12-240" when OFF, else the centre ("24"). */
    public static String lowRangeText() {
        GridStandard s = current();
        return s == OFF ? "12-240" : volts(s.lowCentre());
    }

    // ---- wide range (low centre to mains centre) ----

    /** Bottom of the rated window: 12 V when OFF, else the low centre (12 / 24 / 30 V). */
    public double wideMin() {
        return this == OFF ? SHIPPED_WIDE_MIN : lowCentre();
    }

    /** Top of the rated window: 240 V when OFF, else the mains centre (120 / 240 / 300 V). */
    public double wideMax() {
        return this == OFF ? SHIPPED_WIDE_MAX : mainsCentre();
    }

    /** Lowest supply it still runs on (under-voltage tolerance). */
    public double widePowered() {
        return this == OFF ? SHIPPED_WIDE_POWERED : WIDE_UNDER_TOLERANCE * wideMin();
    }

    /** Highest supply it still runs on; above this it shuts down (over-voltage tolerance). */
    public double wideLimit() {
        return this == OFF ? SHIPPED_WIDE_LIMIT : WIDE_OVER_TOLERANCE * wideMax();
    }

    /** The rated window as text: "12-240" when OFF, "12-120" / "24-240" / "30-300" under a standard. */
    public String wideRangeText() {
        return volts(wideMin()) + "-" + volts(wideMax());
    }

    // ---- mains side ----

    /** Nominal mains voltage: 120, 240 or 300 V. */
    public static double mainsVolts() {
        return current().mainsCentre();
    }

    /** A threshold designed around 120 V, moved onto the mains centre. */
    public static double mains(double at120) {
        return scaled(at120);
    }

    /** A mains lamp's over-voltage limit: {@code shipped} when OFF, else {@link #MAINS_MAX_FACTOR} × the centre. */
    public static double mainsMax(double shipped) {
        GridStandard s = current();
        return s == OFF ? shipped : MAINS_MAX_FACTOR * s.mainsCentre();
    }

    /** A wide-range mains device's threshold (phones): {@code shipped} when OFF, else {@code factor} × the mains centre. */
    public static double mainsBand(double shipped, double factor) {
        GridStandard s = current();
        return s == OFF ? shipped : factor * s.mainsCentre();
    }

    /** The supply window the phones state: "12-240" when OFF, else the mains centre ("240"). */
    public static String mainsRangeText() {
        GridStandard s = current();
        return s == OFF ? "12-240" : volts(s.mainsCentre());
    }

    /**
     * A C:EE addon Speaker threshold (designed around full output at 300 V), moved so full output
     * lands on the mains centre (unchanged when OFF).
     */
    public static double cceeSpeaker(double at300) {
        GridStandard s = current();
        return s == OFF ? at300 : at300 * s.mainsCentre() / CCEE_SPEAKER_NATIVE_VOLTS;
    }

    // ---- Electro Energetics (natively a 300 V world) ----

    /**
     * Factor CEE's own ratings move by: CEE is built around 300 V, so its devices follow the
     * standard relative to that ({@code mains centre / 300}): x0.4 at 12/120, x0.8 at 24/240,
     * x1 at 30/300 and when OFF. Power Grid's ratings use {@link #scale()} instead (natively 12/120).
     */
    public static double ceeFactor() {
        GridStandard s = current();
        return s == OFF ? 1.0 : s.mainsCentre() / CEE_BULB_NATIVE_VOLTS;
    }

    /** Rated voltage a CEE Bulb reaches full light at: 300 V x {@link #ceeFactor()}. */
    public double ceeBulbRating() {
        return this == OFF ? CEE_BULB_NATIVE_VOLTS : mainsCentre();
    }

    /** Voltage a newly placed CEE Creative Battery starts at; {@code fallback} (CEE's 300 V) when OFF. */
    public static double creativeBatteryVolts(double fallback) {
        GridStandard s = current();
        return s == OFF ? fallback : s.mainsCentre();
    }

    // ---- Power Grid bulbs ----

    /** Voltage a Power Grid bulb rated {@code shipped} volts should be rated at instead. */
    public static float pgBulbVolts(float shipped) {
        return current().pgBulbRating(shipped);
    }

    /** UV / IR Bulbs: their mains rating, but never below their shipped 240 V (so 240 V even at 12/120). */
    public static final float SPECTRAL_FLOOR_VOLTS = 240f;

    /** {@link #pgBulbVolts} for this standard: low-voltage bulbs scale with the low side, mains bulbs go to the mains centre. */
    public float pgBulbRating(float shipped) {
        if (shipped <= 0f || this == OFF) {
            return shipped;
        }
        if (shipped <= LOW_VOLTAGE_CEILING) {
            return (float) (shipped * scale);
        }
        return (float) mainsCentre();
    }

    private static String volts(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
