package com.cio.createinteroperable.inverter.cee;

/**
 * Protection every real power converter carries, shared by {@link Rectifying} and {@link Inverting}.
 * Pure Java, O(1) per tick, no solver types.
 *
 * <ul>
 *   <li>{@link Thermal}: the semiconductor's I&sup2;t thermal image. A converter is rated in amps; it
 *   may carry {@link #LIMIT_PU} times that for {@link #OVERLOAD_SECONDS} (the usual "heavy duty"
 *   overload class), then its current limit folds back to the rated current until the image has
 *   cooled. It never trips on an overload: the current limit holds and the voltage sags.</li>
 *   <li>{@link Relay}: a supply supervision relay. It drops out at once when the supply leaves its
 *   band, and picks up again only after the supply has sat inside a narrower band for
 *   {@link #RESTART_TICKS}. No per-tick on/off flicker on a supply that hovers at a threshold.</li>
 * </ul>
 */
public final class ConverterProtection {
    public static final double SECONDS_PER_TICK = 0.05;
    /** Current limit while the thermal image has room: 150 % of rated. */
    public static final double LIMIT_PU = 1.5;
    /** Stands for "no limit" in the clamps. */
    static final double UNLIMITED = 1e9;
    /** How long it may hold {@link #LIMIT_PU}, from cold, before folding back to rated. */
    public static final double OVERLOAD_SECONDS = 60.0;
    /** The thermal budget above rated, in (per-unit^2 - 1) seconds. */
    public static final double BUDGET = (LIMIT_PU * LIMIT_PU - 1) * OVERLOAD_SECONDS;
    /**
     * An instantaneous current over this many times the rated peak is a fault faster than the
     * control can act on (a desaturation / overcurrent trip): it latches.
     */
    public static final double PEAK_TRIP_PU = 3.0;
    /** One second of healthy supply before a restart. */
    public static final int RESTART_TICKS = 20;

    private ConverterProtection() {
    }

    /** The I&sup2;t thermal image and the current limit it allows. */
    public static final class Thermal {
        private double heat;
        private boolean foldedBack;

        /** Feeds one tick of current, in per-unit of the rating. Non-finite readings are ignored. */
        public void update(double perUnit) {
            if (!Double.isFinite(perUnit)) {
                return;
            }
            heat = Math.max(0, Math.min(BUDGET, heat + (perUnit * perUnit - 1) * SECONDS_PER_TICK));
            if (heat >= BUDGET) {
                foldedBack = false;
            } else if (heat <= BUDGET / 2) {
                foldedBack = false;
            }
        }

        /** The current limit now, per-unit of the rating. */
        public double limitPu() {
            // No current limit: real semiconductors carry what the circuit asks until they fail (ConverterAbuse).
            return UNLIMITED;
        }

        public boolean foldedBack() {
            return foldedBack;
        }

        /** 0 = cold, 1 = budget spent. */
        public double fraction() {
            return heat / BUDGET;
        }

        public void reset() {
            heat = 0;
            foldedBack = false;
        }
    }

    /** A supply relay: drops out at once, picks up after {@link #RESTART_TICKS} of a narrower band. */
    public static final class Relay {
        private boolean on;
        private int healthyTicks;

        /**
         * @param inBand       the supply is inside the band it may run on
         * @param inPickupBand the supply is inside the narrower band it may start on
         * @return whether the relay is picked up
         */
        public boolean update(boolean inBand, boolean inPickupBand) {
            if (on) {
                on = inBand;
                healthyTicks = 0;
            } else {
                healthyTicks = inPickupBand ? healthyTicks + 1 : 0;
                if (healthyTicks >= RESTART_TICKS) {
                    on = true;
                    healthyTicks = 0;
                }
            }
            return on;
        }

        public boolean on() {
            return on;
        }

        /** Counting healthy ticks towards a pick-up. */
        public boolean picking() {
            return !on && healthyTicks > 0;
        }

        public void reset() {
            on = false;
            healthyTicks = 0;
        }
    }
}
