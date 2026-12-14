package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;

/**
 * The CEE adapter of a six-pulse thyristor rectifier: the micro-tick elements CEE's solver runs,
 * and the measurements taken from them. What the converter decides (mains supervision, current
 * limit, thermal image, faults) is {@link Rectifying}; nothing here overrides it.
 * {@link RectifierDevice} (DC on CEE pins) and {@link CouplingRectifierDevice} (DC on Power Grid
 * pins) call {@link #begin} from {@code preTick} and {@link #finish} from {@code postTick}.
 *
 * <p><b>Model: an isolated six-pulse thyristor bridge</b> (the AC side floats from the DC side, as
 * through a 1:1 transformer, so either side may be grounded on its own). At each instant two
 * thyristors conduct: one joins the "top" phase to DC+, one joins the "bottom" phase to DC-.</p>
 * <ul>
 *   <li><b>DC side</b> ({@link DcPort}): an EMF equal to the conducting pair's instantaneous
 *   voltage ({@code v_top - v_bottom}) less two device drops ({@link #DIODE_DROP}), held down by
 *   the current limit ({@link Rectifying#dcEmf}), behind {@link #R_ON}. It only conducts forwards.</li>
 *   <li><b>AC side</b> ({@link PhaseLoad}): each phase draws exactly what the bridge passes:
 *   {@code +I_dc} from the top phase, {@code -I_dc} from the bottom one, nothing from the third
 *   (the real 120-degree current blocks).</li>
 *   <li><b>Firing</b>: {@code alpha} degrees after the natural moment, picked by the rotation's
 *   angle; a setpoint is held by a feed-forward {@code alpha = acos(target / natural)} trimmed on
 *   the measured DC (not while in current limit: no wind-up). A soft start fires late
 *   ({@link #ALPHA_START}) and comes down over one second. With no steady rotation the pulses are
 *   held ({@link Rectifying} decides whether that becomes a fault).</li>
 * </ul>
 *
 * <p><b>Coupling.</b> The two sides exchange values one micro-tick apart. On Power Grid (no
 * micro-ticks) the DC current is the per-tick mean Power Grid reports ({@link #reportDeliveredWatts}),
 * and the EMF handed to Power Grid is the per-tick mean pair voltage, held down by the same current
 * limit against the volts measured there.</p>
 */
public final class RectifierCore {
    public static final double MIN_LINE = Rectifying.MIN_LINE;
    public static final double MAX_LINE = Rectifying.MAX_LINE;
    public static final double RATED_DC_VOLTS = Rectifying.RATED_DC_VOLTS;
    static final int TAPS = 64;
    static final int TAP_STEP_TICKS = 4;
    /** Forward drop of one conducting thyristor; two conduct at a time. */
    static final double DIODE_DROP = 0.7;
    /** Conducting resistance of the bridge (two devices + leads), ohms. */
    public static final double R_ON = 0.05;
    /** Kept for the Power Grid side, which drives a voltage source behind this. */
    public static final double R_SOURCE = R_ON;
    public static final double R_OPEN = 1.0e7;
    /** Control board, watts, drawn from the AC side while on (constant power, a switch-mode supply). */
    static final double AUX_WATTS = 15.0;
    static final double ALPHA_START = 150.0;
    static final int SOFT_START_TICKS = 20;
    static final double MAX_ALPHA = 150.0;
    private static final double TRIM_GAIN = 30.0;
    /** The current counts as "at the limit" (the LIMIT lamp) from this fraction of it. */
    static final double LIMIT_SHOWN = 0.98;

    // Settings (the block entity pushes them every tick).
    volatile boolean enabled;
    /** DC volts to hold; 0 = no firing delay (the natural output). */
    volatile double setpoint;
    volatile boolean tripped;

    final double maxPower;
    final double ratedAmps;
    final Rectifying logic;
    /** When finite, the DC watts measured on the far side (Power Grid): the DC current comes from it. */
    volatile double externalWatts = Double.NaN;
    final PhaseLoad[] loads = {new PhaseLoad(), new PhaseLoad(), new PhaseLoad()};
    final DcPort dcPort = new DcPort();

    // What begin() decided for this tick.
    /** In run: the converter is started (its pulses may still be held a moment on an unclear rotation). */
    private boolean inRun;
    /** The pulses fire this tick. */
    private boolean active;
    boolean outputOn;
    /** The DC current limit for this tick, amps. */
    private double limitAmps;
    /** Power Grid side: the DC side's divider gain, learned tick to tick ({@link Rectifying#learnGain}). */
    private double pgGain;
    /** Power Grid side: the EMF the last measured volts answered, and those volts. */
    private double pgEmfBefore = Double.NaN, pgVoltsBefore = Double.NaN;
    /** Power Grid side only: the EMF for this tick. */
    double emf;

    // Control state.
    private int microTicks = 1;
    private double alpha, alphaFloor = ALPHA_START, alphaTrim;
    private int tap = TAPS;
    private int tapTimeout;
    private GridSense.Reading lastReading = GridSense.Reading.NONE;
    /** Per-tick DC current for the Power Grid side, amps. */
    private double externalAmps;
    double lineAvg;
    double dcNatural;

    // Readings.
    final double[] phaseVolts = new double[3];
    final double[] lineVolts = new double[3];
    final double[] phaseAmps = new double[3];
    double dcVolts, dcAmps, dcWatts, acWatts, rippleVolts;
    double hz;
    boolean reversed;
    /** The input is a steady three-phase rotation (false for DC, one phase, or noise). */
    boolean steadyAc;
    /** The current limit held the output down this tick. */
    boolean limited;
    RectifierDevice.State state = RectifierDevice.State.OFF;
    int tapSteps, trips;

    RectifierCore(double maxPower) {
        this(maxPower, MAX_LINE);
    }

    RectifierCore(double maxPower, double maxLine) {
        this.maxPower = maxPower;
        this.logic = new Rectifying(maxPower, maxLine);
        this.ratedAmps = logic.ratedAmps;
    }

    /** Whether the DC output may conduct this tick (else blocked). */
    public boolean outputOn() {
        return outputOn;
    }

    /** Power Grid side: the DC EMF this tick, volts (behind {@link #R_SOURCE}). */
    public double emf() {
        return emf;
    }

    /** Watts delivered on the far (Power Grid) side, measured there: the DC current comes from it. */
    public void reportDeliveredWatts(double watts) {
        externalWatts = watts;
    }

    int tap() {
        return tap;
    }

    /** The firing delay this tick, degrees (0 = as diodes). */
    double alpha() {
        return alpha;
    }

    /** The fault behind the last trip. */
    Rectifying.Fault fault() {
        return logic.fault;
    }

    /** The thermal image is spent: the limit is folded back to the rated current. */
    boolean foldedBack() {
        return logic.thermal.foldedBack();
    }

    /** Start of a tick: decide the firing and set the micro-tickers. */
    void begin(int microTicks) {
        this.microTicks = Math.max(1, microTicks);
        inRun = logic.mayFire(enabled, tripped);
        // Pulses are timed off the rotation: no steady rotation, no pulses (Rectifying turns a lasting
        // loss into a fault).
        active = inRun && lastReading.steady();
        outputOn = active;
        limitAmps = logic.currentLimit();
        if (!inRun) {
            alphaFloor = ALPHA_START;
            alphaTrim = 0;
            alpha = 0;
        } else if (active) {
            alphaFloor = Math.max(0, alphaFloor - ALPHA_START / SOFT_START_TICKS);
            double wanted = 0;
            if (setpoint > 0 && dcNatural > 0) {
                wanted = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, setpoint / dcNatural))));
            }
            alpha = Math.max(alphaFloor, Math.max(0, Math.min(MAX_ALPHA, wanted + alphaTrim)));
        }
        if (Double.isFinite(externalWatts)) {
            externalAmps = active && dcVolts > 1 ? Math.max(0, externalWatts) / dcVolts : 0;
        }
        double[] off = InverterCore.offsets(lastReading.reversed());
        for (int i = 0; i < 3; i++) {
            loads[i].start(this.microTicks, i);
        }
        dcPort.start(outputOn);
        selector.set(lastReading.nextAngle(), lastReading.stepDeg(), off, alpha);
        if (!active) {
            emf = 0;
        }
    }

    /** Picks the conducting pair each micro-tick by the rotation's angle and the firing delay. */
    private final Selector selector = new Selector();

    private final class Selector {
        private double startAngle, step, alphaDeg;
        private double[] off = {0, -120, -240};
        private int lastTick = -1;
        int top, bottom;

        void set(double startAngle, double step, double[] off, double alphaDeg) {
            this.startAngle = startAngle;
            this.step = step;
            this.off = off;
            this.alphaDeg = alphaDeg;
            this.lastTick = -1;
            this.predictedTick = -1;
        }

        /** The pair for {@code microTick}, worked out once per micro-tick whoever asks first. */
        void update(int microTick) {
            if (microTick == lastTick) {
                return;
            }
            lastTick = microTick;
            double best = -Double.MAX_VALUE, worst = Double.MAX_VALUE;
            for (int k = 0; k < 3; k++) {
                double v = Math.sin(Math.toRadians(startAngle + step * microTick - alphaDeg + off[k]));
                if (v > best) {
                    best = v;
                    top = k;
                }
                if (v < worst) {
                    worst = v;
                    bottom = k;
                }
            }
        }

        private int predictedTick = -1;
        private final double[] predicted = new double[3];

        /**
         * Phase {@code k}'s volts at {@code microTick}. CEE solves once per micro-tick, so the last
         * measured value is one step old; it is advanced one step along the grid's own sine (the
         * measured offset from that sine carried over).
         */
        double volts(int k, int microTick) {
            if (predictedTick != microTick) {
                predictedTick = microTick;
                double peak = Math.sqrt(2) * (phaseVolts[0] + phaseVolts[1] + phaseVolts[2]) / 3;
                for (int j = 0; j < 3; j++) {
                    double now = peak * Math.sin(Math.toRadians(startAngle + step * microTick + off[j]));
                    double before = peak * Math.sin(Math.toRadians(startAngle + step * (microTick - 1) + off[j]));
                    predicted[j] = now + (loads[j].voltsDone - before);
                }
            }
            return predicted[k];
        }

        /** The conducting pair's voltage this micro-tick, less two device drops. */
        double pairEmf(int microTick) {
            return top == bottom ? 0 : volts(top, microTick) - volts(bottom, microTick) - 2 * DIODE_DROP;
        }
    }

    /** DC amps the AC side passes this micro-tick: the CEE DC port's last current, or Power Grid's mean. */
    private double dcCurrentDone() {
        return Double.isFinite(externalWatts) ? externalAmps : dcPort.ampsDone;
    }

    /** End of a tick: {@code dcMean} = DC+ minus DC- (CEE: from the port itself; Power Grid: measured there). */
    void finish(double dcMean, int microTicks) {
        boolean external = Double.isFinite(externalWatts);
        double peak;
        if (external) {
            dcVolts = Double.isFinite(dcMean) ? dcMean : 0;
            dcAmps = active ? externalAmps : 0;
            dcWatts = active ? Math.max(0, externalWatts) : 0;
            // Power Grid has no micro-ticks: the same current limit, once a tick, against the volts
            // Power Grid measured.
            double natural = dcPort.meanEmf();
            // The volts measured now answered the EMF set at the last finish ("emf").
            if (active && emf > 0 && Double.isFinite(pgEmfBefore)) {
                pgGain = Rectifying.learnGain(pgGain, dcVolts - pgVoltsBefore, emf - pgEmfBefore);
            }
            pgEmfBefore = active && emf > 0 ? emf : Double.NaN;
            pgVoltsBefore = dcVolts;
            double before = emf > 0 ? emf : dcVolts;
            emf = active ? Rectifying.dcEmf(natural, dcVolts, before, R_SOURCE, pgGain, limitAmps) : 0;
            if (!active) {
                pgGain = 0;
            }
            peak = externalAmps;
            limited = active && peak >= LIMIT_SHOWN * limitAmps;
        } else {
            dcVolts = dcPort.meanVolts();
            dcAmps = dcPort.meanAmps();
            dcWatts = dcPort.meanWatts();
            peak = dcPort.peakAmps;
            limited = active && peak >= LIMIT_SHOWN * limitAmps;
        }
        rippleVolts = external ? dcPort.emfSpread() : dcPort.voltSpread();

        // The input, measured every tick, running or not.
        int samples = Math.min(loads[0].samples, Math.min(loads[1].samples, loads[2].samples));
        double envSum = 0;
        for (int m = 0; m < samples; m++) {
            double a = loads[0].terminal[m], b = loads[1].terminal[m], c = loads[2].terminal[m];
            envSum += Math.max(a, Math.max(b, c)) - Math.min(a, Math.min(b, c));
        }
        dcNatural = samples > 0 ? Math.max(0, envSum / samples - 2 * DIODE_DROP) : 0;
        for (int k = 0; k < 3; k++) {
            lineVolts[k] = samples > 0 ? PhaseLoad.rmsBetween(loads[k], loads[(k + 1) % 3]) : 0;
        }
        lineAvg = (lineVolts[0] + lineVolts[1] + lineVolts[2]) / 3;
        acWatts = 0;
        for (int i = 0; i < 3; i++) {
            PhaseLoad l = loads[i];
            phaseVolts[i] = l.samples > 0 ? Math.sqrt(l.sumV2 / l.samples) : 0;
            phaseAmps[i] = l.samples > 0 ? Math.sqrt(l.sumI2 / l.samples) : 0;
            acWatts += l.samples > 0 ? l.sumVI / l.samples : 0;
        }
        GridSense.Reading reading = samples > 0
                ? GridSense.analyse(loads[0].terminal, loads[1].terminal, loads[2].terminal, samples, microTicks)
                : GridSense.Reading.NONE;
        lastReading = reading;
        steadyAc = reading.steady();
        hz = steadyAc ? reading.hz() : 0;
        reversed = steadyAc && reading.reversed();

        if (logic.finish(inRun, lineVolts, steadyAc, dcAmps, peak)) {
            tripped = true;
            trips++;
        }
        state = logic.state(enabled, tripped, inRun && !tripped, limited, dcAmps);
        if (!active || tripped) {
            return;
        }

        // Firing-delay trim on the measured DC, once soft-started; frozen in current limit (no wind-up).
        if (setpoint > 0 && alphaFloor <= 0 && dcVolts > 0 && !limited) {
            alphaTrim += TRIM_GAIN * (dcVolts - setpoint) / setpoint;
            alphaTrim = Math.max(-45, Math.min(45, alphaTrim));
        } else if (setpoint <= 0) {
            alphaTrim = 0;
        }
        double wanted = Math.cos(Math.toRadians(alpha)) * TAPS;
        if (tapTimeout > 0) {
            tapTimeout--;
        } else if (Math.abs(wanted - tap) > 0.75) {
            tap = Math.max(0, Math.min(TAPS, tap + (wanted > tap ? 1 : -1)));
            tapTimeout = TAP_STEP_TICKS;
            tapSteps++;
        }
    }

    void read(double dcNatural, double lineAvg, int tap) {
        this.dcNatural = dcNatural;
        this.lineAvg = lineAvg;
        this.tap = Math.max(0, Math.min(TAPS, tap));
    }

    /**
     * One phase of the bridge's AC side, phase pin to the star point, connected so that
     * {@link CeeSignConvention#across} is {@code V(phase) - V(star)}: a current sink of what the
     * conducting thyristor passes ({@code +I_dc} for the top phase, {@code -I_dc} for the bottom
     * one, nothing for the third; the control board's supply rides on the same pair), across {@link #R_OPEN}.
     * It is sampled every micro-tick whether the bridge runs or not, which is what lets it start.
     */
    final class PhaseLoad extends MicroTickingElectricalProperties {
        private int index;
        double sumV2, sumI2, sumVI;
        int samples;
        double[] terminal = new double[32];
        /** Phase volts at the last solved micro-tick. */
        double voltsDone;

        static double rmsBetween(PhaseLoad a, PhaseLoad b) {
            int n = Math.min(a.samples, b.samples);
            if (n == 0) {
                return 0;
            }
            double sum = 0;
            for (int i = 0; i < n; i++) {
                double d = a.terminal[i] - b.terminal[i];
                sum += d * d;
            }
            return Math.sqrt(sum / n);
        }

        void start(int microTicks, int index) {
            if (terminal.length < microTicks) {
                terminal = new double[microTicks];
            }
            this.index = index;
            sumV2 = sumI2 = sumVI = 0;
            samples = 0;
        }

        @Override
        public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
            double drawn = 0;
            if (active) {
                selector.update(microTick);
                if (index == 0 && Double.isFinite(externalWatts)) {
                    // Power Grid rectifier: its DC port isn't in CEE's circuit; average the EMF here.
                    dcPort.emfAt(microTick);
                }
                // What the conducting pair passes: the DC current, plus the control board's
                // supply (fed from the bridge, so it too flows in through the top phase and out
                // through the bottom one: the three currents always sum to zero).
                double pair = selector.top == selector.bottom ? 0
                        : selector.volts(selector.top, microTick) - selector.volts(selector.bottom, microTick);
                double idc = Math.max(0, dcCurrentDone()) + (pair > MIN_LINE ? AUX_WATTS / pair : 0);
                if (selector.top != selector.bottom && Double.isFinite(idc)) {
                    drawn = index == selector.top ? idc : index == selector.bottom ? -idc : 0;
                }
            }
            resistance = R_OPEN;
            currentSource = -drawn;
        }

        @Override
        public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
            double vd = CeeSignConvention.across(allVoltages, n1, n2, microTick, totalMicroTicks);
            double drawn = -currentSource + vd / resistance;
            if (!Double.isFinite(vd) || !Double.isFinite(drawn)) {
                return;
            }
            voltsDone = vd;
            if (microTick < terminal.length) {
                terminal[microTick] = vd;
            }
            sumV2 += vd * vd;
            sumI2 += drawn * drawn;
            sumVI += vd * drawn;
            samples++;
        }
    }

    /**
     * The bridge's DC side, DC+ to DC-, connected so that {@link CeeSignConvention#across} is
     * {@code V(DC+) - V(DC-)}: the conducting pair's EMF, held down by the current limit, behind
     * {@link #R_ON} while it would push current forwards, else blocked ({@link #R_OPEN}). On the
     * Power Grid rectifier it is not wired; it only averages the EMF handed to Power Grid ({@link #meanEmf}).
     */
    final class DcPort extends MicroTickingElectricalProperties {
        private boolean on;
        /** DC volts and the current delivered at the last solved micro-tick, and the EMF that drove them. */
        double voltsDone, ampsDone, emfDone;
        /** Whether the DC terminals have been solved at least once (until then it can't know it may conduct). */
        private boolean seen;
        private boolean conducting;
        double peakAmps;
        /** The DC side's incremental divider gain ({@link Rectifying#learnGain}); 0 until learnt (the safe side). */
        private double gain;
        /** The last solved micro-tick's EMF and volts while conducting, for learning the gain. */
        private double gainE = Double.NaN, gainV = Double.NaN;
        private double sumV, sumV2, sumI, sumP, sumE, sumE2;
        private int samples, emfSamples;

        void start(boolean on) {
            this.on = on;
            sumV = sumV2 = sumI = sumP = sumE = sumE2 = 0;
            peakAmps = 0;
            if (!on) {
                gain = 0;
                gainE = gainV = Double.NaN;
            }
            samples = emfSamples = 0;
        }

        /** The natural EMF for this micro-tick (also averaged for Power Grid). */
        double emfAt(int microTick) {
            selector.update(microTick);
            double e = selector.pairEmf(microTick);
            if (!Double.isFinite(e)) {
                e = 0;
            }
            sumE += e;
            sumE2 += e * e;
            emfSamples++;
            return e;
        }

        @Override
        public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
            double e = 0;
            if (on) {
                double natural = emfAt(microTick);
                e = seen ? Rectifying.dcEmf(natural, voltsDone, conducting ? emfDone : voltsDone, R_ON, gain, limitAmps)
                        : natural;
            }
            // A thyristor only passes current forwards: it conducts while the current this micro-tick
            // would be forwards and blocks otherwise, so the solve never sees the DC side driving
            // current back through the bridge. CEE solves once per micro-tick, so the DC volts are
            // predicted the way the clamp predicts them (they follow the EMF on a resistor, hold on
            // a battery).
            double predicted = conducting && Double.isFinite(emfDone) ? voltsDone + gain * (e - emfDone) : voltsDone;
            conducting = on && seen && e > predicted;
            emfDone = e;
            if (conducting) {
                resistance = R_ON;
                currentSource = e / R_ON;
            } else {
                resistance = R_OPEN;
                currentSource = 0;
            }
        }

        @Override
        public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
            double v = CeeSignConvention.across(allVoltages, n1, n2, microTick, totalMicroTicks);
            double i = currentSource - v / resistance;
            if (!Double.isFinite(v) || !Double.isFinite(i)) {
                return;
            }
            voltsDone = v;
            ampsDone = i;
            seen = true;
            if (conducting) {
                if (Double.isFinite(gainE)) {
                    gain = Rectifying.learnGain(gain, v - gainV, emfDone - gainE);
                }
                gainE = emfDone;
                gainV = v;
            } else {
                gainE = gainV = Double.NaN;
            }
            peakAmps = Math.max(peakAmps, Math.abs(i));
            sumV += v;
            sumV2 += v * v;
            sumI += i;
            sumP += v * i;
            samples++;
        }

        double meanVolts() {
            return samples == 0 ? voltsDone : sumV / samples;
        }

        double meanAmps() {
            return samples == 0 ? 0 : sumI / samples;
        }

        double meanWatts() {
            return samples == 0 ? 0 : sumP / samples;
        }

        /** RMS deviation of the DC volts from their mean over the tick: the ripple that is really there. */
        double voltSpread() {
            if (samples == 0) {
                return 0;
            }
            double mean = sumV / samples;
            return Math.sqrt(Math.max(0, sumV2 / samples - mean * mean));
        }

        /** Power Grid side: the mean EMF of the micro-ticks it was asked for. */
        double meanEmf() {
            return emfSamples == 0 ? 0 : Math.max(0, sumE / emfSamples);
        }

        double emfSpread() {
            if (emfSamples == 0) {
                return 0;
            }
            double mean = sumE / emfSamples;
            return Math.sqrt(Math.max(0, sumE2 / emfSamples - mean * mean));
        }
    }
}
