package com.cio.createinteroperable.inverter.cee;

/**
 * What a real three-phase voltage-source inverter's control card decides, kept apart from any
 * solver: pure Java, O(1) per tick, called by the CEE adapter {@link InverterCore} (the CIO and
 * CEE inverters).
 *
 * <p><b>DC bus supervision.</b> A {@link ConverterProtection.Relay} on the DC input
 * ({@link #MIN_DC} .. {@link #MAX_DC}): out of band the bridge stops at once (undervoltage,
 * overvoltage, reversed); it restarts by itself one second after the DC is back inside a narrower
 * band. Not a fault, and no on/off flicker on a DC bus that sags under the inverter's own load.</p>
 *
 * <p><b>Current limit, cycle by cycle.</b> Each micro-tick the leg's EMF is clamped so the filter
 * inductor's current, as the backward-Euler model will solve it, can't pass the limit
 * ({@link #limitEmf}). An overload or a short is held at the limit and the AC voltage sags, as
 * in a real one; it never trips on an overload. The limit is {@link ConverterProtection#LIMIT_PU}
 * of the rated current until the thermal image is spent, then the rated current.</p>
 *
 * <p><b>Faults that trip</b>: an instantaneous current over {@link ConverterProtection#PEAK_TRIP_PU}
 * times the rated peak, which the clamp should never let through (a desaturation trip: a fault
 * faster than the control).</p>
 *
 * <p>Rated in amps per phase, as power semiconductors are: the nameplate power at full output from
 * {@link #MAX_DC} ({@link InverterCore#ratedAmps}).</p>
 */
final class Inverting {
    public static final double MIN_DC = 10.0;
    public static final double MAX_DC = 4000.0;
    static final double PICKUP_LOW = 1.1, PICKUP_HIGH = 0.95;

    /** Rated RMS amps per phase. */
    final double ratedAmps;
    final ConverterProtection.Thermal thermal = new ConverterProtection.Thermal();
    final ConverterProtection.Relay dc = new ConverterProtection.Relay();
    private double lastDc;

    Inverting(double ratedAmps) {
        this.ratedAmps = ratedAmps;
    }

    /** Start of a tick: may the bridge run? */
    boolean mayRun(boolean enabled, boolean tripped) {
        return enabled && !tripped && dc.on();
    }

    /** The instantaneous current limit now, amps (peak). */
    double peakLimit() {
        return thermal.limitPu() * Math.sqrt(2) * ratedAmps;
    }

    /**
     * The leg's EMF for one micro-tick, clamped so the inductor current the solver will find stays
     * within {@code +-limit}. Backward Euler through {@code z = R + L/dt}: the leg is a drive
     * {@code u = e + (L/dt) i_before} behind {@code z}, and {@code i = (u - v) / z}.
     *
     * <p>The terminal voltage {@code v} this micro-tick isn't known before the solve, so it is
     * predicted from how the network answered so far: {@code v = v_before + gain (u - u_before)},
     * {@code gain} being the load's divider seen through {@code z} (0 on a short, 1 open, between
     * for a load; see {@link #gain}). Exact for a short, an open circuit and resistive loads.</p>
     *
     * @param driveBefore the drive {@code u} the last solved micro-tick used
     */
    static double limitEmf(double emf, double vBefore, double driveBefore, double iBefore, double r, double lOverDt,
                           double gain, double limit) {
        if (!Double.isFinite(emf)) {
            return 0;
        }
        if (!Double.isFinite(vBefore) || !Double.isFinite(iBefore) || !Double.isFinite(driveBefore)) {
            return emf;
        }
        double z = r + lOverDt;
        // Capped below 1: in a steady state the bound is |u - v| <= limit z whatever the gain, so it
        // always holds; the gain only sets how fast the EMF may move between micro-ticks.
        double g = Double.isFinite(gain) ? Math.max(0, Math.min(MAX_GAIN, gain)) : 0;
        double base = vBefore - g * driveBefore;
        double lo = (base - limit * z) / (1 - g), hi = (base + limit * z) / (1 - g);
        double u = emf + lOverDt * iBefore;
        return Math.max(lo, Math.min(hi, u)) - lOverDt * iBefore;
    }

    /** The highest divider gain used (an open load): bounds the step the EMF may take. */
    static final double MAX_GAIN = 0.999;

    /**
     * The load's divider gain {@code Z / (Z + z)} from the last tick's RMS volts and amps at the
     * leg's terminal. No current with volts on the pins is an open load (1); nothing measured yet is
     * taken as a short (0: the safe side, only for the first tick).
     */
    static double gain(double volts, double amps, double z, double limit) {
        if (!Double.isFinite(volts) || !Double.isFinite(amps)) {
            return 0;
        }
        if (amps < 1e-3 * limit) {
            return volts > 1 ? 1 : 0;
        }
        double load = volts / amps;
        return load / (load + z);
    }

    /**
     * End of a tick: watches the DC bus and the currents. Returns {@code true} when a fault latched
     * this tick (the caller trips).
     *
     * @param inRun      the bridge ran this tick
     * @param dcMean     mean DC volts this tick
     * @param worstAmps  the highest phase RMS current this tick
     * @param peakAmps   the highest instantaneous phase current this tick
     */
    boolean finish(boolean inRun, double dcMean, double worstAmps, double peakAmps) {
        lastDc = Double.isFinite(dcMean) ? dcMean : 0;
        dc.update(lastDc >= MIN_DC && lastDc <= MAX_DC, lastDc >= PICKUP_LOW * MIN_DC && lastDc <= PICKUP_HIGH * MAX_DC);
        if (!inRun) {
            thermal.update(0);
            return false;
        }
        thermal.update(worstAmps / ratedAmps);
        if (peakAmps > ConverterProtection.PEAK_TRIP_PU * Math.sqrt(2) * ratedAmps) {
            dc.reset();
            return true;
        }
        return false;
    }

    /** The state while not running. */
    InverterDevice.State standbyState(boolean enabled, boolean tripped) {
        if (tripped) {
            return InverterDevice.State.TRIPPED;
        }
        if (!enabled) {
            return InverterDevice.State.OFF;
        }
        if (lastDc <= -MIN_DC) {
            return InverterDevice.State.REVERSED;
        }
        if (lastDc > MAX_DC) {
            return InverterDevice.State.OVERVOLTAGE;
        }
        if (lastDc < MIN_DC) {
            return InverterDevice.State.NO_DC;
        }
        return InverterDevice.State.STARTING;
    }

    /** The forming voltage's scale from the RMS current loop: 1 = untouched. */
    private double voltageScale = 1.0;
    /** Per-tick gain of the RMS current loop. */
    static final double CURRENT_LOOP_GAIN = 0.5;

    /**
     * The outer current loop a forming inverter runs on top of the instantaneous clamp: the clamp
     * holds the peak, which lets a clipped sine's RMS pass the limit; this lowers the voltage
     * reference until the worst phase's RMS current sits at the limit (voltage-reduction current
     * limiting), and lets it back up as the load drops. Called once a tick while forming.
     *
     * @return the scale for the modulation, in (0, 1]
     */
    double currentLoop(double worstAmps) {
        double limitRms = thermal.limitPu() * ratedAmps;
        if (Double.isFinite(worstAmps) && limitRms > 0) {
            double error = (limitRms - worstAmps) / limitRms;
            voltageScale *= 1 + CURRENT_LOOP_GAIN * Math.max(-0.9, Math.min(0.2, error));
            voltageScale = Math.max(0.02, Math.min(1.0, voltageScale));
        }
        return voltageScale;
    }

    double voltageScale() {
        return voltageScale;
    }

    /** Stopped: the next start begins from the full reference again (under the soft start). */
    void resetCurrentLoop() {
        voltageScale = 1.0;
    }

    /** Over the rated current, or held by the limit: shown as LIMIT. */
    boolean overloaded(double worstAmps, boolean limited) {
        return limited || voltageScale < 0.999 || worstAmps > ratedAmps * 1.001;
    }
}
