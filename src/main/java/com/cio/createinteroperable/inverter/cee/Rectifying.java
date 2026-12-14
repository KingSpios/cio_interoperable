package com.cio.createinteroperable.inverter.cee;

/**
 * What a real three-phase thyristor rectifier (a six-pulse phase-controlled converter with its
 * control card) decides, kept apart from any solver: pure Java, O(1) per tick, called by the CEE
 * adapter {@link RectifierCore} (used by the CEE Rectifier and the Grid-Coupling Rectifier).
 *
 * <p><b>Mains supervision.</b> The firing pulses are timed off the three-phase rotation, so the
 * card watches it and blocks the pulses (the DC output goes dead) when it can't be trusted:</p>
 * <ul>
 *   <li>Undervoltage / overvoltage: a {@link ConverterProtection.Relay} on the voltage between
 *   phases ({@link #MIN_LINE} .. the case's maximum). Out of band it stops at once; it restarts by
 *   itself one second after the mains are back inside a narrower band. Not a fault.</li>
 *   <li>Phase loss: one voltage between phases under {@link #PHASE_LOSS_RATIO} of the highest for
 *   {@link #SUPERVISION_TICKS}. A bridge does not "run as diodes" on two phases: it blocks.</li>
 *   <li>No rotation (DC, one phase, a machine spinning up): no steady three-phase sequence for
 *   {@link #SUPERVISION_TICKS}; it blocks the same way.</li>
 *   <li>A phase loss or a lost rotation <i>while firing</i> latches a fault ({@link Fault}), reset
 *   by switching it off and on. In standby it only shows the reason and waits.</li>
 * </ul>
 *
 * <p><b>Current limit.</b> The card retards the firing angle so the DC current never exceeds the
 * limit: per micro-tick the bridge's EMF is the lower of the firing angle's natural voltage and
 * the DC side's last voltage plus the drop the limit current makes across the bridge
 * ({@link #dcEmf}). On a passive load or a battery that settles on the limit current in a few
 * micro-ticks with no overshoot; the DC voltage sags instead. The limit is
 * {@link ConverterProtection#LIMIT_PU} of rated until the thermal image is spent, then rated
 * ({@link ConverterProtection.Thermal}). An overload never trips.</p>
 *
 * <p><b>Faults that trip</b>: a current over {@link ConverterProtection#PEAK_TRIP_PU} times rated
 * at any instant (faster than the firing control can act), and the supervision faults above.</p>
 *
 * <p>Rated in amps, as real converters are: rated DC current = nameplate watts / {@link #RATED_DC_VOLTS}.</p>
 */
public final class Rectifying {
    public static final double MIN_LINE = 10.0;
    public static final double MAX_LINE = 4000.0;
    /** The nameplate's reference: rated DC amps = nameplate watts / this. */
    public static final double RATED_DC_VOLTS = 4000.0;
    /** The narrower band it picks up on: 10 % over the minimum, 5 % under the maximum. */
    static final double PICKUP_LOW = 1.1, PICKUP_HIGH = 0.95;
    /** The lowest voltage between phases, over the highest, that still counts as three phases. */
    static final double PHASE_LOSS_RATIO = 0.7;
    /** How long a phase loss or a missing rotation must last before it counts (0.5 s). */
    static final int SUPERVISION_TICKS = 10;

    /** Why a latched trip happened. */
    public enum Fault {
        NONE, SHORT, PHASE_LOSS, SYNC_LOSS;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    final double ratedAmps;
    final double maxLine;
    final ConverterProtection.Thermal thermal = new ConverterProtection.Thermal();
    final ConverterProtection.Relay mains = new ConverterProtection.Relay();

    private int unbalancedTicks, unsyncedTicks;
    // What the last supervision saw (for the state shown in standby).
    private boolean overvoltage, noAc, unbalanced, unsynced;
    /** The fault behind the last trip. */
    Fault fault = Fault.NONE;

    Rectifying(double maxPower, double maxLine) {
        this.ratedAmps = maxPower / RATED_DC_VOLTS;
        this.maxLine = maxLine;
    }

    /** Start of a tick: may the bridge fire? */
    boolean mayFire(boolean enabled, boolean tripped) {
        return enabled && !tripped && mains.on();
    }

    /** The DC current limit now, amps. */
    double currentLimit() {
        return thermal.limitPu() * ratedAmps;
    }

    /**
     * The bridge's DC EMF for one step (a CEE micro-tick, or a Power Grid tick): the firing angle's
     * natural pair voltage, held down so the current {@code (e - v) / rOn} can't pass
     * {@code limitAmps}. The DC voltage {@code v} of this step isn't known before the solve, so it
     * is predicted from how the DC side answered: {@code v = v_before + gain (e - e_before)},
     * {@code gain} being the DC side's divider seen through {@code rOn} ({@link #learnGain}). In a steady
     * state that is {@code e <= v + rOn limit} whatever the gain, so it holds on a battery as on a
     * resistor; the gain only lets the EMF rise quickly into a light load.
     *
     * @param emfBefore the EMF the last step drove (the DC volts, if it was blocked)
     */
    static double dcEmf(double natural, double dcVoltsBefore, double emfBefore, double rOn, double gain, double limitAmps) {
        if (!Double.isFinite(natural)) {
            return 0;
        }
        if (!Double.isFinite(dcVoltsBefore) || !Double.isFinite(emfBefore)) {
            return Math.max(0, natural);
        }
        double g = Double.isFinite(gain) ? Math.max(0, Math.min(MAX_GAIN, gain)) : 0;
        double cap = (dcVoltsBefore - g * emfBefore + rOn * limitAmps) / (1 - g);
        return Math.max(0, Math.min(natural, cap));
    }

    /** The highest divider gain used (an open load): bounds the step the EMF may take. */
    static final double MAX_GAIN = 0.999;

    /**
     * The DC side's incremental divider gain {@code dV / dE}, learned from two steps while the bridge
     * conducted: what the DC voltage did when the EMF moved (the six-pulse ripple moves it every
     * micro-tick). Incremental, not {@code V / I}: a battery behind 0.5 ohm looks like a light load
     * by {@code V / I} but answers like a stiff one. Returns {@code previous} when the EMF barely
     * moved or a reading isn't finite. In [0, 1]; {@link #dcEmf} caps it at {@link #MAX_GAIN} for its
     * division, the conduction test uses it as it is.
     */
    static double learnGain(double previous, double dV, double dE) {
        if (!Double.isFinite(dV) || !Double.isFinite(dE) || Math.abs(dE) < GAIN_MIN_STEP) {
            return previous;
        }
        return Math.max(0, Math.min(1, dV / dE));
    }

    /** The least EMF step, volts, that teaches the gain anything. */
    static final double GAIN_MIN_STEP = 0.05;

    /**
     * End of a tick. Watches the mains, the current and the thermal image, and says what state the
     * rectifier is in. Returns {@code true} when a fault latched this tick (the caller trips).
     *
     * @param firing     the bridge was in run this tick (pulses may still have been held for a
     *                   moment while the rotation was unclear)
     * @param lineVolts  RMS volts between phases, L1-L2, L2-L3, L3-L1
     * @param steady     a steady three-phase rotation was seen
     * @param dcAmps     mean DC current this tick
     * @param peakAmps   highest instantaneous DC current this tick
     */
    boolean finish(boolean firing, double[] lineVolts, boolean steady, double dcAmps, double peakAmps) {
        double max = 0, min = Double.MAX_VALUE, sum = 0;
        for (double v : lineVolts) {
            double x = Double.isFinite(v) ? v : 0;
            max = Math.max(max, x);
            min = Math.min(min, x);
            sum += x;
        }
        double avg = sum / lineVolts.length;
        overvoltage = max > maxLine;
        noAc = avg < MIN_LINE;
        unbalanced = !noAc && min < PHASE_LOSS_RATIO * max;
        unsynced = !noAc && !steady;
        unbalancedTicks = unbalanced ? unbalancedTicks + 1 : 0;
        unsyncedTicks = unsynced ? unsyncedTicks + 1 : 0;
        boolean phaseLost = unbalancedTicks >= SUPERVISION_TICKS;
        boolean syncLost = unsyncedTicks >= SUPERVISION_TICKS;
        boolean voltsOk = !noAc && !overvoltage;
        boolean pickup = avg >= PICKUP_LOW * MIN_LINE && max <= PICKUP_HIGH * maxLine;
        mains.update(voltsOk && !phaseLost && !syncLost, pickup && !unbalanced && !unsynced);

        if (!firing) {
            thermal.update(0);
            return false;
        }
        thermal.update(Math.abs(dcAmps) / ratedAmps);
        Fault now = peakAmps > ConverterProtection.PEAK_TRIP_PU * ratedAmps ? Fault.SHORT
                : Fault.NONE;
        if (now != Fault.NONE) {
            fault = now;
            mains.reset();
            return true;
        }
        return false;
    }

    /** The state to show. {@code limited}: the current limit held the output down this tick. */
    RectifierDevice.State state(boolean enabled, boolean tripped, boolean firing, boolean limited, double dcAmps) {
        if (tripped) {
            return RectifierDevice.State.TRIPPED;
        }
        if (!enabled) {
            return RectifierDevice.State.OFF;
        }
        if (firing) {
            return limited || Math.abs(dcAmps) > ratedAmps * 1.001 ? RectifierDevice.State.LIMIT : RectifierDevice.State.RUNNING;
        }
        if (overvoltage) {
            return RectifierDevice.State.OVERVOLTAGE;
        }
        if (noAc) {
            return RectifierDevice.State.NO_AC;
        }
        if (unbalanced) {
            return RectifierDevice.State.PHASE_LOSS;
        }
        if (unsynced) {
            return RectifierDevice.State.NO_SYNC;
        }
        return RectifierDevice.State.STARTING;
    }
}
