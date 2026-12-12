package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.CIOGlyphs;
import com.cio.createinteroperable.powerkit.cpg.DebRectifierBlockEntity;
import com.cio.createinteroperable.grid.Pool;

/**
 * Static per-model parameters for a Power Kit. One instance per tier.
 *
 * <p>Every Kit takes <b>one grid feed</b> and steps it down internally to a
 * regulated 12&nbsp;V Power Feed. Tier 1 takes a fixed 120&nbsp;V. Tiers
 * 2&ndash;4 are <b>substations</b>: a Create slider taps the intake for one of
 * several nominal voltages, and they add a regulated 120&nbsp;V feed. Tiers
 * 3&ndash;4 also carry a regulated <b>Line Outlet</b> whose voltage is its own,
 * not the intake's ({@link Substation#lineVolts}). No outlet is a straight
 * pass-through: every one is a regulated source whose draw is billed onto the
 * intake through the kit. The two {@link Pool}s are load buckets, not separate
 * ports.</p>
 *
 * <p><b>Every</b> tier runs a real Power Grid {@code ThermalBehaviour}
 * ({@link #thermalOverheatCelsius}, {@link #thermalMaxPowerWatts}): the Kit's
 * own I&sup2;R + step-down conversion losses heat a core that a Create encased
 * fan can cool (PG's {@code AirCurrent} mixin cools any {@code ThermalBehaviour}
 * in a fan's path), and past the overheat point the board detonates.</p>
 *
 * <p><b>12&nbsp;V pools were scaled 10&times; on 2026-10-04</b> (caps &times;10,
 * step-down resistance &divide;10 so the feed sags the same volts and loses
 * the same fraction at its new rated current). That 12&nbsp;V power still
 * comes through the intake, so each {@link #thermalMaxPowerWatts} grew by
 * the extra heat at rated load (intake I&sup2;R + 12&nbsp;V conversion loss,
 * worst intake tap), keeping every tier's old thermal headroom.</p>
 *
 * <p>Capacity model, per pool: <b>soft cap</b> = every appliance on it stays
 * powered at or below; above it the pool faults and sheds, arming the
 * {@link DebRectifierBlockEntity#FAULT_GRACE_TICKS} fuse. <b>hard cap</b> =
 * grossly over &rarr; the board explodes. On a substation the MV soft/hard
 * caps and the intake resistance come from the selected {@link Substation.Mode},
 * not the record's own {@code mv*} fields (those stay as a sane fallback).</p>
 */
public record DebTier(
        double lvSoftCapWatts, double lvHardCapWatts, double lvInternalResistance,
        double mvSoftCapWatts, double mvHardCapWatts, double mvInternalResistance,
        int rangeBlocks, double brownoutFraction,
        /** {@code ThermalBehaviour} overheat point (&deg;C) &mdash; past it the board detonates unless fan-cooled. */
        double thermalOverheatCelsius,
        /** Steady dissipation (W) whose equilibrium temperature is the overheat point; feed more and the core climbs. */
        double thermalMaxPowerWatts,
        /** Substation extras (multi-tap intake, regulated 120 V feed, Line Outlet). {@code null} for tier 1. */
        Substation substation) {

    /**
     * The tier-2/3/4 additions: a set of selectable intake taps, one shared
     * step-down resistance, and the Line Outlet's voltages.
     */
    public record Substation(
            Mode[] modes,                  // slider index -> tap; index 0 is the default
            double mvStepDownResistance,   // series R on the regulated intake->120 V feed (see feedResistance)
            /**
             * Voltages the Line Outlet (pins 2/3) can give, picked on the tier-4
             * control panel; one entry = fixed (tier 3); empty = no Line Outlet (tier 2).
             * Independent of the intake tap: the outlet is a regulated converter that
             * steps up or down to its own voltage.
             */
            double[] lineVolts,
            /** Index into {@link #lineVolts} a new kit starts on. */
            int lineDefault) {

        /** The regulated 120 V feed's series R as the circuit sees it: near ideal (see {@link DebTier#FEED_OHMS}). */
        public double mvStepDownResistance() {
            return Math.min(mvStepDownResistance, FEED_OHMS);
        }

        public boolean hasLineOutlet() {
            return lineVolts.length > 0;
        }

        /** The Line Outlet's voltage at {@code index} (clamped); 0 without a Line Outlet. */
        public double lineVoltsAt(int index) {
            return lineVolts.length == 0 ? 0.0 : lineVolts[Math.max(0, Math.min(lineVolts.length - 1, index))];
        }

        /** One selectable intake tap. */
        public record Mode(
                String label, double volts,
                double softCapWatts, double hardCapWatts,
                double primaryInternalResistance) {
            /** Slider label with the lightning-bolt glyph prefixed (e.g. bolt, space, "240 V") — value boxes, the tap picker and goggles use this; {@link #label} stays plain for the viewer plates. */
            public String display() {
                return com.cio.createinteroperable.CIOGlyphs.volts(label);
            }
        }
    }

    /**
     * "Tier 2 &mdash; Power Kit" &mdash; a whole house. 12&nbsp;V side runs the
     * lights + electronics + a run of CPG LV fixtures off the Power Feed;
     * 120&nbsp;V side runs every kitchen appliance at once (&asymp;4.8&nbsp;kW)
     * before shedding. Two intake taps: <b>120&nbsp;V</b> (default, 4.8&nbsp;kW)
     * and 240&nbsp;V (9.6&nbsp;kW &mdash; the same ~40&nbsp;A band, so the
     * same conductors carry twice the power; the lossy 1.5&nbsp;&Omega; intake
     * drops to 0.9&nbsp;&Omega;, ~15&nbsp;% loss at the soft cap instead of the
     * 120&nbsp;V tap's ~50&nbsp;%). No Line Outlet, so on the 240&nbsp;V tap the
     * whole 120&nbsp;V pool is behind the real 240&rarr;120 step-down (the kit is
     * a transformer): its caps are metered on the secondary and scaled by the
     * 90&nbsp;% step-down efficiency (8.64&nbsp;kW soft / 13.5&nbsp;kW hard), so
     * the intake still tops out at the rated 9.6&nbsp;kW / 40&nbsp;A.
     */
    public static final DebTier TIER_2 = new DebTier(
            900.0, 1_600.0, 0.015,     // 12 V pool caps; 12 V step-down R
            4_800.0, 7_500.0, 1.5,     // fallback MV caps + intake R (= default 120 V tap)
            40, 0.80,
            300.0, 4_300.0, // overheat at 300 C; ~4.3 kW steady reaches it (both pools at rated load on the 120 V tap, ~3.6 kW, sit just under; the 240 V tap at its scaled soft caps ~1.9 kW)
            new Substation(
                    new Substation.Mode[] {
                            new Substation.Mode("120 V", 120.0, 4_800.0, 7_500.0, 1.5),
                            new Substation.Mode("240 V", 240.0, 9_600.0, 15_000.0, 0.9),
                    },
                    0.05,     // intake->120 regulated feed series R (clamped to FEED_OHMS)
                    new double[0], 0)); // no Line Outlet

    /**
     * "Tier 1 &mdash; Improvised" &mdash; a single room. 120&nbsp;V intake
     * stepped down to a regulated 12&nbsp;V feed; runs 120&nbsp;V appliances off
     * the Crayfish link on a tight budget. No 120&nbsp;V outlet pins. Short
     * range, lossy step-down, high primary loss.
     */
    public static final DebTier TIER_1 = new DebTier(
            400.0, 700.0, 0.040,       // 12 V pool caps; 12 V step-down R
            600.0, 1_500.0, 2.0,
            16, 0.80,
            200.0, 260.0, // cheap parts: overheat at 200 C; ~260 W steady reaches it (both pools at rated load ~200 W, so a fan is real headroom, overload cooks it)
            null);

    /**
     * "Tier 3 &mdash; Commercial" &mdash; 8 heavy CPG appliances on the Power
     * Feeds + a full Crayfish house. Three intake taps: <b>120&nbsp;V</b>
     * (default, 12&nbsp;kW soft cap), 240&nbsp;V (20&nbsp;kW) and 480&nbsp;V
     * (40&nbsp;kW &mdash; ~83&nbsp;A, the same current band as the 240&nbsp;V
     * tap; intake R 1.0&nbsp;&Omega; for the same ~17&nbsp;% loss at the soft
     * cap). The Line Outlet is fixed at 240&nbsp;V whatever the tap (this kit
     * has no control panel to pick another) and, like the 120&nbsp;V feed, is
     * billed against the 120&nbsp;V pool's caps. Real thermal model on the
     * temperature viewer; the budget is sized so the 480&nbsp;V tap at rated
     * load needs the same relative fan help the 240&nbsp;V tap did before it
     * (~1.4&times;).
     */
    public static final DebTier TIER_3 = new DebTier(
            3_000.0, 5_000.0, 0.006,   // 12 V pool caps; 12 V step-down R
            12_000.0, 18_000.0, 0.13,  // fallback MV caps + intake R (= default 120 V mode)
            64, 0.80,
            350.0, 9_600.0,            // overheat at 350 C; ~9.6 kW steady dissipation reaches it
            new Substation(
                    new Substation.Mode[] {
                            new Substation.Mode("120 V", 120.0, 12_000.0, 18_000.0, 0.13),
                            new Substation.Mode("240 V", 240.0, 20_000.0, 32_000.0, 0.50),
                            new Substation.Mode("480 V", 480.0, 40_000.0, 64_000.0, 1.00),
                    },
                    0.03,     // intake->120 regulated feed series R
                    new double[] {240.0}, 0)); // Line Outlet: fixed 240 V (no panel to pick another)

    /**
     * "Tier 4 &mdash; Industrial" &mdash; a substation proper. Three intake
     * taps: <b>120&nbsp;V</b> (default, 16&nbsp;kW), 240&nbsp;V (28&nbsp;kW),
     * and 1&nbsp;kV (120&nbsp;kW &mdash; a factory floor at ~120&nbsp;A, the
     * same current band as the lower taps). The Line Outlet's voltage
     * (120&nbsp;V / 240&nbsp;V / 1&nbsp;kV, default 240&nbsp;V) is picked on the
     * control panel, independently of the tap, and is billed against the
     * 120&nbsp;V pool's caps like the 120&nbsp;V feed. Internal
     * resistance is picked so each tap loses ~15&nbsp;% to I&sup2;R at its own
     * soft cap; the 1&nbsp;kV tap runs far cooler per kilowatt, so its
     * headroom is real. Bigger thermal budget to match.
     */
    public static final DebTier TIER_4 = new DebTier(
            4_000.0, 7_000.0, 0.005,   // 12 V pool caps; 12 V step-down R
            28_000.0, 44_000.0, 0.35,  // fallback MV caps + intake R (= 240 V tap)
            96, 0.80,
            420.0, 22_100.0,           // overheat at 420 C; ~22.1 kW steady dissipation reaches it
            new Substation(
                    new Substation.Mode[] {
                            new Substation.Mode("120 V", 120.0, 16_000.0, 24_000.0, 0.13),
                            new Substation.Mode("240 V", 240.0, 28_000.0, 44_000.0, 0.35),
                            new Substation.Mode("1 kV", 1000.0, 120_000.0, 190_000.0, 1.25),
                    },
                    0.03,     // intake->120 regulated feed series R
                    new double[] {120.0, 240.0, 1000.0}, 1)); // Line Outlet, picked on the control panel; starts at 240 V

    /**
     * Series resistance of every regulated outlet (12 V, 120 V): near ideal, so an
     * outlet delivers the voltage its label says, not a sagging share of the intake.
     */
    public static final double FEED_OHMS = 0.001;

    /**
     * The EMF of a regulated outlet: its labelled voltage, held while the intake is at or
     * above the tier's brownout fraction of its tap voltage and falling away in proportion
     * below it (0 with no intake), times the pool's power-factor voltage ({@code poolFactor},
     * which the control panel's levers lower). The outlet no longer follows every volt the
     * intake sags by.
     */
    public static double regulatedEmf(double nominalOut, double intakeVolts, double tapVolts,
                                      double brownoutFraction, double poolFactor) {
        if (tapVolts <= 0.0 || intakeVolts <= 0.0) {
            return 0.0;
        }
        double cover = Math.min(1.0, intakeVolts / (tapVolts * brownoutFraction));
        // Past PowerKitGuard.UNREGULATED x the tap the regulator can't hold it: the outlet rises with the intake.
        return nominalOut * cover * PowerKitGuard.outletRise(intakeVolts / tapVolts) * poolFactor;
    }

    /** True if this tier energises the 120&nbsp;V appliance pool at all. */
    public boolean servesMediumVoltage() {
        return mvSoftCapWatts > 0;
    }

    /** True if this tier is a substation (multi-tap intake, regulated 120 V feed, mode slider). */
    public boolean hasSubstation() {
        return substation != null;
    }

    public double softCapWatts(Pool pool) {
        return pool == Pool.LV ? lvSoftCapWatts : mvSoftCapWatts;
    }

    public double hardCapWatts(Pool pool) {
        return pool == Pool.LV ? lvHardCapWatts : mvHardCapWatts;
    }

    /** Series loss (&Omega;) on the intake &mdash; transformer + rectifier. */
    public double primaryInternalResistance() {
        return mvInternalResistance;
    }

    /** Series resistance (&Omega;) on the regulated 12&nbsp;V Power Feed output. */
    public double stepDownResistance() {
        return Math.min(lvInternalResistance, FEED_OHMS);
    }

    /** Bus voltage below this (V) means the pool browns out and does not energise its appliances this tick. */
    public double brownoutVolts(Pool pool) {
        return pool.nominalVoltage * brownoutFraction;
    }
}
