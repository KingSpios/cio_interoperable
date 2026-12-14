package com.cio.createinteroperable.bridge;

/**
 * The coupling engine: everything electrical that joins a Power Grid port to an Electro Energetics port,
 * for every block that does it (the Grid Coupler {@code double_coupler}, the Mini Grid Coupler). Free of
 * Minecraft, Power Grid and Electro Energetics types so it is unit-tested on its own ({@code GridCouplingTest}).
 * One instance per block; the block entity is an adapter only: it reads both ports, calls {@link #tick} once
 * per electrical tick, hands each solver its {@link Drive}, sets the diode branches from the {@link Step}
 * and shows a {@link Trip}. Blocks that are devices (the Mini) add a {@link Rating} on top; the Grid
 * Coupler has none.
 *
 * <p><b>Readings carry their drive.</b> The block entity sees this tick's PG solve (driven by what it
 * set last tick) and the CEE solve that finished last tick (driven by what it set two ticks ago). Each
 * reading therefore comes with the EMF and resistance its own solve was driven with ({@link PgSide},
 * {@link CeeSide}), so nothing here has to guess the lag.</p>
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
 * coupler disarms like it does on AC. Three checks catch it, each before a bad value reaches a solver:
 * {@link Impedance#nonPassive()} (the receiver answers a push with a negative resistance; rho never
 * matches one, since {@code rho + R = 0} blows up in a single solve), {@link Runaway} (growing swings, and
 * after the soft start a run-off in one direction) and {@link #physical} (anything non-finite or beyond
 * {@link #MAX_VOLTS} / {@link #MAX_AMPS}, on readings and on drives alike).</p>
 *
 * <p>Checked against the real solvers (PG 0.6.2 JavaMNA, CEE 1.2.0-132 {@code Network.runSolver}) with
 * the real tick order, and on linear stand-ins: solar into accumulators (also at dusk), stiff and very
 * soft sources, resistors from 20 ohm to 5 kOhm, both motors (constant-power loads), reverse pressure,
 * source switch-off, AC at 1, 43 and 50 Hz.</p>
 */
public final class GridCoupling {
    /** Passive tap: what an open (off, swinging, disarmed or tripped) coupler presents on both sides. */
    public static final double SENSE = 1_000_000.0;
    /** Series resistance PG is driven through on the AC mirror path (the coupler's long-standing value). */
    public static final double DELIVERY = 0.05;
    /** Weight of each new reflected-load reading on the AC mirror path (unchanged from before). */
    public static final double MIRROR_SMOOTHING = 0.5;
    /**
     * Range {@code rho} may follow the receiver within, ohms (it only sets how fast the link settles). The
     * top is far above any real load so an all-but-open receiver is matched too: below it, the wave
     * reflected off a high-resistance receiver is held by the diode and leaves up to twice the source
     * voltage trapped on the far side.
     */
    public static final double RHO_MIN = 0.5;
    public static final double RHO_MAX = 1.0e9;
    /** Smallest receiver current {@link Impedance} reads a resistance from, amps (an open tap at 1 V still counts). */
    static final double MIN_READ_AMPS = 1.0e-9;
    /** Below this many volts a sample counts as zero, so numerical noise around 0 V is not a "crossing". */
    static final double ZERO_EPS = 1.0e-3;

    public enum Path { OPEN, WAVE, AC_MIRROR }

    /** Which way the coupler lets power through this tick; {@link #OFF} also while its switch is moving or it is disarmed. */
    public enum Direction { OFF, PG_TO_CEE, CEE_TO_PG }

    /** Why the coupler opened by itself this tick. Both read "Disarmed due to unstable voltage" in game. */
    public enum Trip { NONE, AC, UNSTABLE }

    /**
     * The PG port this tick: voltage at the coupling source (inside the diode), current from PG into it,
     * and the EMF and resistance that solve was driven with.
     */
    public record PgSide(double v, double i, double emf, double rho) {
    }

    /**
     * The CEE port from the last finished solve: per-micro-tick voltage (+ pin minus - pin) and current
     * from the coupler into CEE, and the EMF and resistance that solve was driven with.
     */
    public record CeeSide(double[] v, double[] i, double emf, double rho) {
    }

    /** One tick's answer: the drive for both solvers, the trip verdict, and which PG branch conducts. */
    public record Step(Drive drive, Trip trip, Direction direction) {
        /** CPG -&gt; CEE diode branch closed. */
        public boolean forwardDiode() {
            return drive.path() == Path.WAVE && direction == Direction.PG_TO_CEE;
        }

        /** CEE -&gt; CPG diode branch closed. */
        public boolean reverseDiode() {
            return drive.path() == Path.WAVE && direction == Direction.CEE_TO_PG;
        }

        /** Plain-wire branch closed (AC mirror, and open: the open tap needs a path for its sense current). */
        public boolean plainWire() {
            return drive.path() != Path.WAVE;
        }
    }

    private final Impedance impedance = new Impedance();
    private final Runaway runawayAmps = new Runaway(0.5);
    private final Runaway runawayVolts = new Runaway(5.0);
    private final AcTracker acTracker = new AcTracker();
    private double mirrorResistance = SENSE;

    /** Forget everything (a block entity reloaded, or the link was rebuilt). */
    public void reset() {
        impedance.reset();
        runawayAmps.reset();
        runawayVolts.reset();
        acTracker.reset();
        mirrorResistance = SENSE;
    }

    /** The wave resistance in use (for tests and debugging). */
    public double rho() {
        return impedance.rho();
    }

    /**
     * One electrical tick. With {@link Direction#OFF} (or no CEE solve yet) the link is open. Every
     * check runs before anything reaches a solver: readings that no block can make, AC fed from CPG,
     * a non-passive receiver, growing swings or a run-off, and a drive that is not finite all open the
     * link this very tick with a {@link Trip}; the block entity then disarms.
     */
    public Step tick(Direction direction, PgSide pg, CeeSide cee) {
        Drive drive = OPEN;
        Trip trip = Trip.NONE;
        if (direction != Direction.OFF && cee.v().length > 0) {
            boolean pgSource = direction == Direction.PG_TO_CEE;
            acTracker.update(cee.v());
            if (!physical(pg.v(), pg.i(), cee.v(), cee.i())) {
                trip = Trip.UNSTABLE;           // non-finite or beyond anything a block can make
            } else if (pgSource && acTracker.isAc(2)) {
                trip = Trip.AC;
            } else if (!pgSource && acTracker.isAc(1)) {
                double vAc = acValue(cee.v());
                mirrorResistance = mirrorResistance(mirrorResistance, vAc, pg.i());
                drive = mirror(vAc, mirrorResistance);
            } else {
                // rho follows the receiving side: CEE in CPG -> CEE, PG (inside its diode) in CEE -> CPG.
                double rho = pgSource
                        ? impedance.update(mean(cee.v()), mean(cee.i()), cee.emf(), cee.rho())
                        : impedance.update(pg.v(), -pg.i(), pg.emf(), pg.rho());
                drive = wave(pg.rho(), cee.rho(), rho, pg.v(), pg.i(), cee.v(), cee.i());
                // Both detectors see every tick, so neither misses a turning point. A run-off in one
                // direction only counts for the current through the coupler, and only once the soft start
                // is over (closing is itself one): the port voltage may ramp for reasons of its own, such
                // as another coupler or a generator on the same net spinning up.
                boolean amps = runawayAmps.update(mean(cee.i()), impedance.settled());
                boolean volts = runawayVolts.update(mean(cee.v()));
                if (amps || volts || impedance.nonPassive())
                    trip = Trip.UNSTABLE;
            }
            if (trip == Trip.NONE && !physical(drive))
                trip = Trip.UNSTABLE;
            if (trip != Trip.NONE)
                drive = OPEN;
        }
        if (direction == Direction.OFF)
            acTracker.reset();
        if (drive.path() != Path.WAVE) {
            impedance.reset();
            runawayAmps.reset();
            runawayVolts.reset();
        }
        if (drive.path() != Path.AC_MIRROR)
            mirrorResistance = SENSE;
        return new Step(drive, trip, direction);
    }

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
        /** Smallest change of current between two ticks that counts as a reading of the receiver, amps. */
        static final double MIN_DELTA_AMPS = 1.0e-3;
        /**
         * How far the drive must have moved between two solves (volts at the last current, or this
         * fraction of the port voltage if larger) for the slope to be a reading of the receiver. Below it
         * a change is the receiver's own doing, and a battery creeping up 0.01 V a tick would make its
         * reading 30 % wrong.
         */
        static final double DRIVE_MOVED_VOLTS = 0.05;
        static final double DRIVE_MOVED_FRACTION = 1.0e-3;
        /** Unexplained negative slopes in a row that mark the receiver as non-passive. */
        static final int NON_PASSIVE_TICKS = 4;
        /** A change of the receiver's current by more than this fraction in one tick means it is a different load now. */
        static final double RECEIVER_CHANGED = 0.5;

        private double rho = SENSE;
        private double target = SENSE;
        private double lastV;
        private double lastI;
        private double lastEmf;
        private double lastUsed = SENSE;
        private boolean hasLast;
        /** Whether {@link #target} has come from a reading at all (an idle link never settles). */
        private boolean measured;
        /** Last incremental reading; kept while the current holds still, so a battery keeps its low rho. */
        private double incremental = Double.MAX_VALUE;
        private int nonPassive;

        public void reset() {
            rho = SENSE;
            lastUsed = SENSE;
            target = SENSE;
            hasLast = false;
            measured = false;
            incremental = Double.MAX_VALUE;
            nonPassive = 0;
        }

        public double rho() {
            return rho;
        }

        /**
         * True once rho has reached a target read from the receiver: the soft start (and any later step
         * down) is over. A link that has read nothing yet (its diode blocks, nothing flows) never is.
         */
        public boolean settled() {
            return measured && rho <= target;
        }

        /**
         * True when the receiver has answered {@link #NON_PASSIVE_TICKS} changes of the drive in a row
         * with a negative resistance: it gives more back the harder it is pushed, which no exchange can
         * hold (see {@link Runaway}).
         */
        public boolean nonPassive() {
            return nonPassive >= NON_PASSIVE_TICKS;
        }

        /** {@link #update(double, double, double, double)} without knowing the drive: every change counts as the drive's. */
        public double update(double vReceiver, double iReceiver) {
            return update(vReceiver, iReceiver, Double.NaN, rho);
        }

        /**
         * One call per tick on the wave path, with the receiving side's port voltage and current and the
         * EMF and resistance the coupler drove it with for that solve.
         *
         * <p>When the drive moved, the slope between two ticks is the receiver's own resistance. Only a
         * positive one is a resistance to follow. A negative one is never matched (the receiver would then
         * solve against {@code rho + R = 0}, which is how a negative resistance reached 10^17 V in one
         * tick); {@link #NON_PASSIVE_TICKS} of them in a row mark the receiver as non-passive. When only
         * the receiver moved, there is no reading; a big change (a lamp switched off) only drops the old
         * one, which belongs to a load that is gone.</p>
         */
        public double update(double vReceiver, double iReceiver, double driveEmf, double used) {
            boolean hold = false;
            if (hasLast) {
                double di = iReceiver - lastI;
                // How far the drive's line moved at the last current: the push the receiver answered.
                double pushed = Double.isNaN(driveEmf) || Double.isNaN(lastEmf)
                        ? Double.POSITIVE_INFINITY
                        : Math.abs((driveEmf - used * lastI) - (lastEmf - lastUsed * lastI));
                boolean driveMoved = pushed > Math.max(DRIVE_MOVED_VOLTS, DRIVE_MOVED_FRACTION * Math.abs(lastV));
                if (driveMoved && Math.abs(di) > Math.max(MIN_DELTA_AMPS, 1.0e-3 * Math.abs(iReceiver))) {
                    double slope = (vReceiver - lastV) / di;
                    if (slope > 0) {
                        incremental = slope;
                        nonPassive = 0;
                    } else {
                        nonPassive++;           // pushed harder, gave more back: not a resistance
                        hold = true;
                    }
                } else if (!driveMoved && Math.abs(di) > RECEIVER_CHANGED * Math.max(Math.abs(iReceiver), Math.abs(lastI))) {
                    incremental = Double.MAX_VALUE;
                    nonPassive = 0;
                }
            }
            if (!hold && Math.abs(iReceiver) > MIN_READ_AMPS) {
                double apparent = vReceiver / iReceiver;
                // A receiver pushing back (V/I < 0) tells nothing about its resistance; keep the last incremental.
                double candidate = apparent > 0 ? Math.min(apparent, incremental) : incremental;
                if (candidate < Double.MAX_VALUE) {
                    target = Math.max(RHO_MIN, Math.min(RHO_MAX, candidate));
                    measured = true;
                }
            }
            lastV = vReceiver;
            lastI = iReceiver;
            lastEmf = driveEmf;
            lastUsed = used;
            hasLast = true;
            rho = rho > target ? Math.max(target, rho * 0.5) : target;
            return rho;
        }
    }

    /** Largest port voltage any block of either mod can make, volts; beyond it the link has run away. */
    public static final double MAX_VOLTS = 1.0e6;
    /** Largest port current, amps; beyond it the link has run away. */
    public static final double MAX_AMPS = 1.0e6;

    static boolean within(double x, double limit) {
        return Double.isFinite(x) && Math.abs(x) <= limit;
    }

    /**
     * Whether both ports read like a real circuit: finite and below {@link #MAX_VOLTS} / {@link #MAX_AMPS}.
     * Checked every tick before anything is handed to either solver, so a runaway that slips past the
     * swing and ramp checks in one tick still never reaches a solve, and NaN never reaches saved state.
     */
    public static boolean physical(double vPg, double iPg, double[] vCee, double[] iCee) {
        if (!within(vPg, MAX_VOLTS) || !within(iPg, MAX_AMPS))
            return false;
        for (double v : vCee)
            if (!within(v, MAX_VOLTS))
                return false;
        for (double i : iCee)
            if (!within(i, MAX_AMPS))
                return false;
        return true;
    }

    /** Whether a drive is safe to hand to the solvers (finite, EMFs below {@link #MAX_VOLTS}, resistances positive). */
    public static boolean physical(Drive d) {
        return within(d.pgEmf(), MAX_VOLTS) && within(d.ceeEmf(), MAX_VOLTS)
                && Double.isFinite(d.pgResistance()) && d.pgResistance() > 0
                && Double.isFinite(d.ceeResistance()) && d.ceeResistance() > 0;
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
        /** Steps in one direction, each more than {@link #GROWTH} times the one before, that mean a runaway. */
        static final int RAMP_STEPS = 4;
        private final double floor;
        private boolean has;
        private double last;
        private double extremum;
        private int dir;
        private double lastSwing;
        private int growing;
        private double lastStep;
        private int rising;

        public Runaway(double floor) {
            this.floor = floor;
        }

        public void reset() {
            has = false;
            dir = 0;
            lastSwing = 0;
            growing = 0;
            lastStep = 0;
            rising = 0;
        }

        /** {@link #update(double, boolean)} without the ramp check (swings only). */
        public boolean update(double x) {
            return update(x, false);
        }

        /**
         * Feeds this tick's value; true once the swings have grown {@link #SWINGS} times in a row, or,
         * with {@code watchRamps}, once it has run off in one direction with every step more than
         * {@link #GROWTH} times the last for {@link #RAMP_STEPS} steps. Pass {@code watchRamps} only once
         * the soft start is over ({@link Impedance#settled()}): closing is itself such a ramp.
         */
        public boolean update(double x, boolean watchRamps) {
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
            boolean accelerating = watchRamps && nd != 0 && nd == dir
                    && Math.abs(d) > GROWTH * Math.abs(lastStep) && Math.abs(d) > floor;
            rising = accelerating ? rising + 1 : 0;
            lastStep = d;
            if (nd != 0)
                dir = nd;
            last = x;
            return growing >= SWINGS || rising >= RAMP_STEPS;
        }
    }

    /**
     * A reading to two decimals for the goggles. Rounds in {@code long}, not {@code int}: the old
     * {@code Math.round(float)} saturated at {@code Integer.MAX_VALUE}, so anything past 21.47 million
     * showed as 2.1474836E7.
     */
    public static String twoDecimals(double v) {
        if (!Double.isFinite(v))
            return "?";
        double r = Math.round(v * 100.0) / 100.0;
        return Math.abs(r) < 1.0e7 ? Double.toString(r) : String.format(java.util.Locale.ROOT, "%.0f", r);
    }

    public static double rms(double[] v) {
        if (v.length == 0)
            return 0;
        double s = 0;
        for (double x : v)
            s += x * x;
        return Math.sqrt(s / v.length);
    }

    public static double mean(double[] v) {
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

    /** {@link #wave(double, double, double, double, double, double[], double[])} with rho unchanged since both solves. */
    public static Drive wave(double rho, double vPg, double iPg, double[] vCee, double[] iCee) {
        return wave(rho, rho, rho, vPg, iPg, vCee, iCee);
    }

    /**
     * One tick of the wave exchange: PG gets CEE's wave, CEE gets PG's, both behind {@code rho}. The
     * diode is not decided here; it is a solved part of the PG circuit.
     *
     * <p>Each wave is measured with the smaller of the resistance its own side was driven through
     * ({@code rhoPgUsed}, {@code rhoCeeUsed}) and the new {@code rho}. When rho steps up (a load switched off) the current read
     * was set by the old, lower one; the new one would multiply it into twice the source voltage, or
     * 120 kV on an open circuit. When rho steps down (the soft start) the new one is the gentler.</p>
     *
     * @param rhoPgUsed  the resistance PG was driven through for the solve read here
     * @param rhoCeeUsed the resistance CEE was driven through for the solve read here
     * @param rho   this tick's wave resistance ({@link Impedance})
     * @param vPg   PG port voltage at the coupling source (inside the diode), this tick's PG solve
     * @param iPg   current from PG into the coupling source, same solve
     * @param vCee  CEE port voltage per micro-tick (+ pin minus - pin), last CEE solve
     * @param iCee  current from the coupler into CEE per micro-tick, same solve
     */
    public static Drive wave(double rhoPgUsed, double rhoCeeUsed, double rho,
                             double vPg, double iPg, double[] vCee, double[] iCee) {
        double a = vPg + Math.min(rhoPgUsed, rho) * iPg;
        double rc = Math.min(rhoCeeUsed, rho);
        int n = Math.min(vCee.length, iCee.length);
        double[] c = new double[n];
        for (int k = 0; k < n; k++)
            c[k] = vCee[k] - rc * iCee[k];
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

    /**
     * The device layer: a nameplate rating that smokes above a threshold and fails if held past a hard
     * limit for a grace period. Only for blocks that are devices (the Mini Grid Coupler); the Grid Coupler
     * is a connector and has none. Unrelated to {@link Trip}, which guards the exchange itself.
     */
    public static final class Rating {
        private final double smokeWatts;
        private final double popWatts;
        private final int graceTicks;
        private int overTicks;

        public Rating(double smokeWatts, double popWatts, int graceTicks) {
            this.smokeWatts = smokeWatts;
            this.popWatts = popWatts;
            this.graceTicks = graceTicks;
        }

        /** One call per server tick with the watts crossing; true on the tick it fails. */
        public boolean update(double watts) {
            overTicks = watts > popWatts ? overTicks + 1 : 0;
            if (overTicks >= graceTicks) {
                overTicks = 0;
                return true;
            }
            return false;
        }

        /** 0 below the smoke threshold, rising to 1 at the hard limit (how thick the smoke is). */
        public double heat(double watts) {
            if (watts <= smokeWatts)
                return 0;
            return Math.min(1.0, (watts - smokeWatts) / (popWatts - smokeWatts));
        }
    }
}
