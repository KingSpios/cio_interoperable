package com.cio.createinteroperable.bridge;

/**
 * The electrical maths of the Grid Coupler ({@code double_coupler}), kept free of Minecraft, Power Grid
 * and Electro Energetics types so it can be unit-tested on its own ({@code GridCouplerLinkTest}).
 *
 * <p><b>What the coupler is.</b> A set of large connectors with a direction switch: it carries current
 * one way (a diode), never transforms power, and has no ratings. The two solvers cannot see each other,
 * so each side is handed a stand-in for the other side once per tick.</p>
 *
 * <p><b>DC (and AC slow enough to look like DC within a tick): the wave exchange.</b> Each side's
 * outgoing wave is measured at its own port, {@code a = V_pg + rho * I_pg} on Power Grid (I_pg = current
 * from PG into the coupler) and {@code c = V_cee - rho * I_cee} on Electro Energetics (I_cee = current from
 * the coupler into CEE). PG is then handed a source {@code c} behind {@code rho}, CEE a source {@code a}
 * behind {@code rho}. With the same {@code rho} on both sides this is passive whatever the one-tick
 * delays are, so it cannot chase its own tail, and it settles on exactly the current a real wire would
 * carry, with the power on both sides equal. {@code rho} only decides how fast it settles, never where:
 * it follows the receiving side's resistance ({@link Impedance}), which makes reflections vanish, so a
 * lamp goes dark the tick its source stops and a battery takes its charging current within about a
 * second.</p>
 *
 * <p><b>The diode.</b> It is a real Power Grid diode ({@code PNJunctionWire}, solved with the rest of the
 * PG circuit inside each tick) between the PG + terminal and the coupling source, forward for CPG -&gt;
 * CEE and reversed for CEE -&gt; CPG. Deciding "conduct or block" from waves a tick old let the link
 * open and reclose in loops against soft sources such as solar; a solved junction cannot. Being on the
 * PG side keeps the coupler identical on every Electro Energetics version.</p>
 *
 * <p><b>AC from CEE (CEE -&gt; CPG while the CEE port voltage keeps reversing, {@link AcTracker}): the
 * resistive mirror.</b> PG is DC-only and solves once per tick, and a DC stand-in on the CEE side would
 * fight the AC. So the coupler keeps its long-standing translation for AC: PG is driven at the CEE side's
 * voltage ({@link #acValue}) behind {@link #DELIVERY} through a plain wire, and CEE sees a resistor equal
 * to the load PG presents. CEE and CPG lamps rise and fall together with the phase, at any frequency.</p>
 *
 * <p><b>CPG -&gt; CEE into a live CEE AC line.</b> A one-way DC link cannot feed a live AC line; in real
 * life the fault current trips the protection. The coupler trips open on a reversal inside a tick or a
 * second reversal ({@link AcTracker}); a single polarity flip is not AC. The block entity shows the arc,
 * plays the step sound and waits to be re-armed through Off.</p>
 *
 * <p><b>Unstable voltage.</b> The wave exchange is stable against anything passive. A side that behaves
 * as a negative resistance is not passive, and no exchange can hold it: the link then swings back and
 * forth with each swing larger than the last. Electro Energetics 1.2 dev produces exactly that when
 * accumulators sit behind a Voltage Regulator (its topology optimizer folds them onto the regulator's
 * input with the wrong sign of internal resistance; 1.1.x does not have that optimizer path). Real
 * out-of-step (power-swing) protection trips on growing swings; {@link Runaway} does the same, and the
 * coupler disarms like it does on AC.</p>
 *
 * <p>Checked against the real solvers (PG 0.6.2 JavaMNA, CEE 1.2.0-132 {@code Network.runSolver}) with
 * the real tick order, and on linear stand-ins: solar into accumulators (also at dusk), stiff and very
 * soft sources, resistors from 20 ohm to 5 kOhm, both motors (constant-power loads), reverse pressure,
 * source switch-off, AC at 1, 43 and 50 Hz.</p>
 */
public final class GridCouplerLink {
    /** Passive tap: what an open (off, swinging, disarmed or tripped) coupler presents on both sides. */
    public static final double SENSE = 1_000_000.0;
    /** Series resistance PG is driven through on the AC mirror path (the coupler's long-standing value). */
    public static final double DELIVERY = 0.05;
    /** Weight of each new reflected-load reading on the AC mirror path (unchanged from before). */
    public static final double MIRROR_SMOOTHING = 0.5;
    /** Range {@code rho} may follow the receiver within, ohms (it only sets how fast the link settles). */
    public static final double RHO_MIN = 0.5;
    public static final double RHO_MAX = 10_000.0;
    /** Below this many volts a sample counts as zero, so numerical noise around 0 V is not a "crossing". */
    static final double ZERO_EPS = 1.0e-3;

    private GridCouplerLink() {
    }

    public enum Path { OPEN, WAVE, AC_MIRROR }

    /** What each solver is handed for its next solve: a source behind a resistance on each side. */
    public record Drive(double pgEmf, double pgResistance, double ceeEmf, double ceeResistance, Path path) {
    }

    public static final Drive OPEN = new Drive(0, SENSE, 0, SENSE, Path.OPEN);

    /**
     * The wave resistance {@code rho}, one per coupler. It follows the receiving side's resistance: the
     * smaller of its apparent resistance ({@code |V / I|}) and its incremental resistance (the change in V
     * over the change in I between ticks). For a lamp both are its resistance; for a battery the
     * incremental one is its internal resistance, where {@code |V / I|} would be far larger and settle
     * slowly. On closing it starts at the open tap and halves each tick down to that target, so neither
     * side sees the other's dead 0 V as a short in the first tick.
     */
    public static final class Impedance {
        private double rho = SENSE;
        private double target = SENSE;
        private double lastV;
        private double lastI;
        private boolean hasLast;
        /** Last incremental reading; kept while the current holds still, so a battery keeps its low rho. */
        private double incremental = Double.MAX_VALUE;

        public void reset() {
            rho = SENSE;
            target = SENSE;
            hasLast = false;
            incremental = Double.MAX_VALUE;
        }

        public double rho() {
            return rho;
        }

        /** One call per tick on the wave path, with the receiving side's port voltage and current. */
        public double update(double vReceiver, double iReceiver) {
            if (Math.abs(iReceiver) > 1.0e-6) {
                if (hasLast && Math.abs(iReceiver - lastI) > 1.0e-3 * Math.abs(iReceiver))
                    incremental = Math.abs((vReceiver - lastV) / (iReceiver - lastI));
                double candidate = Math.min(Math.abs(vReceiver / iReceiver), incremental);
                target = Math.max(RHO_MIN, Math.min(RHO_MAX, candidate));
            }
            lastV = vReceiver;
            lastI = iReceiver;
            hasLast = true;
            rho = rho > target ? Math.max(target, rho * 0.5) : target;
            return rho;
        }
    }

    /** Whether the samples change sign anywhere inside the tick (strictly, ignoring near-zero samples). */
    public static boolean crossesWithin(double[] v) {
        double last = 0;
        for (double x : v) {
            if (Math.abs(x) <= ZERO_EPS)
                continue;
            if (last != 0 && Math.signum(x) != Math.signum(last))
                return true;
            last = x;
        }
        return false;
    }

    /** Upper bound on the remembered gap between two reversals, ticks: the AC verdict outlives the last reversal by at most twice this. */
    static final int MAX_INTERVAL = 100;

    /**
     * Watches the CEE port voltage for reversals (AC), one call per finished CEE solve. A reversal is a
     * strict change of sign between real samples, inside a tick or across ticks. The verdict holds for
     * twice the gap between the last two reversals, so it follows the line's own frequency (1 Hz and
     * 50 Hz alike) and lets go once the reversals stop. Lives in the block entity; reset whenever the
     * coupler is open.
     */
    public static final class AcTracker {
        private int tick;
        private double lastSign;
        private int lastReversal = -1;
        private int interval;
        private int reversals;
        private boolean within;

        public void reset() {
            tick = 0;
            lastSign = 0;
            lastReversal = -1;
            interval = 0;
            reversals = 0;
            within = false;
        }

        public void update(double[] v) {
            tick++;
            within = crossesWithin(v);
            int seen = 0;
            for (double x : v) {
                if (Math.abs(x) <= ZERO_EPS)
                    continue;
                double s = Math.signum(x);
                if (lastSign != 0 && s != lastSign)
                    seen++;
                lastSign = s;
            }
            if (seen > 0) {
                interval = Math.min(MAX_INTERVAL, lastReversal < 0 ? tick : tick - lastReversal);
                lastReversal = tick;
                reversals += seen;
            }
        }

        /**
         * AC right now: a reversal inside this tick, or at least {@code minReversals} reversals with the
         * last one still within twice the gap before it.
         */
        public boolean isAc(int minReversals) {
            if (within)
                return true;
            return reversals >= minReversals && lastReversal >= 0 && tick - lastReversal <= 2 * Math.max(1, interval);
        }
    }

    /**
     * Growing-swing (out-of-step) detector for one quantity, one call per tick on the wave path. A swing
     * is the distance between two turning points; {@link #SWINGS} swings in a row, each more than
     * {@link #GROWTH} times the one before and above {@code floor}, mean the link is running away. A
     * settling link's swings shrink, a ramp (closing, dusk, a regulator stepping) has no turning points,
     * and a bounded cycle (a motor's load steps) keeps its size, so none of them count.
     */
    public static final class Runaway {
        static final double GROWTH = 1.25;
        static final int SWINGS = 3;
        private final double floor;
        private boolean has;
        private double last;
        private double extremum;
        private int dir;
        private double lastSwing;
        private int growing;

        public Runaway(double floor) {
            this.floor = floor;
        }

        public void reset() {
            has = false;
            dir = 0;
            lastSwing = 0;
            growing = 0;
        }

        /** Feeds this tick's value; true once the swings have grown {@link #SWINGS} times in a row. */
        public boolean update(double x) {
            if (!Double.isFinite(x))
                return true;
            if (!has) {
                has = true;
                last = x;
                extremum = x;
                return false;
            }
            double d = x - last;
            int nd = Math.abs(d) <= 1.0e-9 * Math.max(1.0, Math.abs(x)) ? 0 : (d > 0 ? 1 : -1);
            if (nd != 0 && dir != 0 && nd != dir) {         // `last` was a turning point
                double swing = Math.abs(last - extremum);
                growing = lastSwing > 0 && swing > GROWTH * lastSwing && swing > floor ? growing + 1 : 0;
                lastSwing = swing;
                extremum = last;
            }
            if (nd != 0)
                dir = nd;
            last = x;
            return growing >= SWINGS;
        }
    }

    public static double rms(double[] v) {
        if (v.length == 0)
            return 0;
        double s = 0;
        for (double x : v)
            s += x * x;
        return Math.sqrt(s / v.length);
    }

    static double mean(double[] v) {
        if (v.length == 0)
            return 0;
        double s = 0;
        for (double x : v)
            s += x;
        return s / v.length;
    }

    /**
     * The one value PG gets for a tick of CEE AC on the mirror path: the RMS (power-equivalent, no sign)
     * when the samples cross zero inside the tick, otherwise the signed value, so slow AC keeps its shape
     * and polarity tick by tick. This is what the coupler has always handed PG, at any micro-tick count.
     */
    public static double acValue(double[] v) {
        return crossesWithin(v) ? rms(v) : signedRms(v);
    }

    /** RMS carrying the sign of the mean: the value itself for DC, the power-equivalent magnitude for ripple. */
    static double signedRms(double[] v) {
        double r = rms(v);
        return mean(v) < 0 ? -r : r;
    }

    /**
     * One tick of the wave exchange: PG gets CEE's wave, CEE gets PG's, both behind {@code rho}. The
     * diode is not decided here; it is a solved part of the PG circuit.
     *
     * @param rho   this tick's wave resistance ({@link Impedance})
     * @param vPg   PG port voltage at the coupling source (inside the diode), this tick's PG solve
     * @param iPg   current from PG into the coupling source, same solve
     * @param vCee  CEE port voltage per micro-tick (+ pin minus - pin), last CEE solve
     * @param iCee  current from the coupler into CEE per micro-tick, same solve
     */
    public static Drive wave(double rho, double vPg, double iPg, double[] vCee, double[] iCee) {
        double a = vPg + rho * iPg;
        int n = Math.min(vCee.length, iCee.length);
        double[] c = new double[n];
        for (int k = 0; k < n; k++)
            c[k] = vCee[k] - rho * iCee[k];
        return new Drive(signedRms(c), rho, a, rho, Path.WAVE);
    }

    /**
     * AC mirror (CEE -&gt; CPG, AC): the next reflected resistance the CEE side presents, eased like
     * before. {@code current} is the resistance presented so far.
     */
    public static double mirrorResistance(double current, double vCee, double iPg) {
        double target = SENSE;
        if (Math.abs(iPg) > 1.0e-4)
            target = Math.max(DELIVERY, Math.min(SENSE, Math.abs(vCee) / Math.abs(iPg)));
        return current + (target - current) * MIRROR_SMOOTHING;
    }

    /** AC mirror drive: PG at {@code vCee} ({@link #acValue}) behind {@link #DELIVERY}, CEE a plain resistor. */
    public static Drive mirror(double vCee, double mirrorResistance) {
        return new Drive(vCee, DELIVERY, 0, mirrorResistance, Path.AC_MIRROR);
    }
}
