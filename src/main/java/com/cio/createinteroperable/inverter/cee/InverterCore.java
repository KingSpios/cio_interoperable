package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;

/**
 * The inverter's physics and control, kept apart from Electro Energetics' device plumbing so the
 * solver tests run it on CEE's own solver off-line. {@link InverterDevice} calls {@link #begin}
 * from {@code preTick} and {@link #finish} from {@code postTick}.
 *
 * <p><b>Model: an averaged two-level three-phase bridge</b> (the standard average model of a PWM
 * voltage-source inverter). Each phase leg switches its output between the DC rails thousands of
 * times a second. Averaged over a switching period that is an EMF of {@code e = d * Vdc} with the
 * duty {@code d} in {@code [-1/2, +1/2]} measured from the DC midpoint. So:</p>
 * <ul>
 *   <li><b>AC side</b> ({@link Leg}): per phase, the EMF {@code e} behind the bridge's switch
 *   resistance {@link #R_ON} and a filter inductor {@link #L_FILTER}, solved each micro-tick with
 *   the backward-Euler companion model ({@code R + L/dt}, history current {@code (L/dt) i}).
 *   The highest phase peak is {@code Vdc / 2}: {@code Vdc / (2 sqrt 2) = 0.354 Vdc} RMS per phase
 *   at full modulation ({@code m = 1}, sine PWM). The AC side floats from the DC side, as if through
 *   a 1:1 isolation transformer, so its star point (Neutral) can be grounded on its own.</li>
 *   <li><b>DC side</b> ({@link DcPort}): the bridge stores nothing, so the DC current is
 *   {@code i_dc = sum(d_k i_k)}: exactly the AC power over the DC volts, including power flowing
 *   back (it then charges the DC side). Losses are the I&sup2;R in the switches and filter, solved
 *   by CEE, plus {@link #AUX_WATTS} for the control board (a switch-mode supply: constant power).</li>
 * </ul>
 *
 * <p><b>Coupling.</b> CEE solves each network once per micro-tick and can't hold a ratio that
 * changes inside a tick, so the two sides exchange values one micro-tick apart: the legs use the
 * DC volts solved one micro-tick earlier, and the DC port draws the current the legs carried one
 * micro-tick earlier. With 32 micro-ticks a tick that is 1.6 ms; the energy mismatch is the change
 * of the DC volts over two micro-ticks, zero on a steady bus ({@code InverterBridgeSolveTest}
 * measures it).</p>
 *
 * <p><b>Control.</b></p>
 * <ul>
 *   <li>Forming its own grid: sine PWM at the panel's frequency, modulation from the measured DC
 *   (feed-forward {@code m = V_target 2 sqrt 2 / Vdc}) trimmed by a slow loop on the measured phase
 *   volts (what real inverters do to cancel the filter's drop). {@code m} never exceeds 1: when the
 *   DC is too low for the setting, the output is simply lower. Setpoint 0 = full modulation.
 *   A one-second soft start ramps {@code m}.</li>
 *   <li>Following a grid ({@link GridTie}): a current-controlled bridge. The EMF each micro-tick is
 *   chosen so the inductor current reaches the reference ({@code e = v_grid + R i_ref +
 *   L (i_ref - i) / dt}, a deadbeat controller), the reference in phase with the grid's voltage
 *   (unity power factor). The EMF is still bounded by {@code Vdc / 2}: with too little DC the
 *   current isn't reached, as in a real one.</li>
 * </ul>
 *
 * <p><b>Protection and supervision</b> are {@link Inverting}'s (the control card): a DC bus relay
 * with hysteresis and a restart delay, a cycle-by-cycle current limit applied here in each leg
 * ({@link Inverting#limitEmf}), the thermal image's fold-back, and a latched trip only for a
 * current faster than the control. Rated in amps per phase: the nameplate power at the highest
 * output ({@link #MAX_DC} in, {@code m = 1}): 20 kW gives 4.71 A.</p>
 */
final class InverterCore {
    public static final double MIN_DC = Inverting.MIN_DC;
    public static final double MAX_DC = Inverting.MAX_DC;
    public static final double MIN_HZ = 1.0;
    public static final double MAX_HZ = 100.0;
    public static final double DEFAULT_HZ = 50.0;
    static final int TAPS = 64;
    static final int TAP_STEP_TICKS = 4;
    /** Switch + filter resistance per phase, ohms. */
    static final double R_ON = 0.05;
    /** Output filter inductance per phase, henries. */
    static final double L_FILTER = 0.005;
    static final double R_OPEN = 1.0e7;
    /** Control board, watts (a switch-mode supply: constant power from the DC bus while on). */
    static final double AUX_WATTS = 15.0;
    static final int SOFT_START_TICKS = 20;
    /** Per-tick gain of the slow output-voltage trim (forming, with a setpoint). */
    private static final double TRIM_GAIN = 0.2;
    private static final double SECONDS_PER_TICK = 0.05;

    /** Peak phase RMS a bridge gives from {@code dc} at full modulation: {@code dc / (2 sqrt 2)}. */
    static double maxPhaseRms(double dc) {
        return Math.max(0, dc) / (2 * Math.sqrt(2));
    }

    /** Rated RMS amps per phase: the nameplate power at full output from {@link #MAX_DC}. */
    static double ratedAmps(double maxPower) {
        return maxPower / (3 * maxPhaseRms(MAX_DC));
    }

    // Settings, pushed by the block entity every tick.
    volatile boolean enabled;
    volatile double frequency = DEFAULT_HZ;
    /** Phase-to-neutral RMS to hold; 0 = full modulation. */
    volatile double setpoint;
    volatile boolean reversed;
    /** Run its own grid whatever is on the output (no listening, no following, no backing off). */
    volatile boolean override;
    /** Set when tripped; cleared by the block entity when switched on again. */
    volatile boolean tripped;

    final double maxPower;
    final double ratedAmps;
    final GridTie grid;
    final Inverting logic;
    final Leg[] legs = {new Leg(), new Leg(), new Leg()};
    final DcPort dcPort = new DcPort();

    // Control state.
    private double angle;
    private double ramp;
    private double trim = 1.0;
    private double modulation;
    /** This tick's instantaneous current limit per leg, amps. */
    private double peakLimit;
    private int tap = TAPS;
    private int tapTimeout;
    private boolean active, forming, following;
    private int microTicks = 1;
    private double capHz = 20.0 / 6.0;
    private double dcMean;
    private double effectiveHz;

    // Readings (main thread only: written in finish, read by the block entity).
    final double[] phaseVolts = new double[3];
    /** RMS volts between phases, measured: L1-L2, L2-L3, L3-L1. */
    final double[] lineVolts = new double[3];
    final double[] phaseAmps = new double[3];
    /** Mean power out of each phase, watts; negative when power flows back in. */
    final double[] phaseWatts = new double[3];
    double acWatts;
    /** Mean DC current drawn, amps; negative when the bridge charges the DC side. */
    double dcAmps;
    InverterDevice.State state = InverterDevice.State.OFF;
    /** Counts tap changes (the modulation moving 1/64: a sound only) and trips. */
    int tapSteps;
    int trips;
    /** Why the last trip happened: always a short now (an overload is held by the current limit). */
    boolean lastTripWasShort;
    /** The current limit held a leg down this tick. */
    boolean limited;

    InverterCore(double maxPower, long seed) {
        this.maxPower = maxPower;
        this.ratedAmps = ratedAmps(maxPower);
        this.grid = new GridTie(seed);
        this.logic = new Inverting(ratedAmps);
    }

    /** The thermal image is spent: the limit is folded back to the rated current. */
    boolean foldedBack() {
        return logic.thermal.foldedBack();
    }

    double dcVolts() {
        return dcMean;
    }

    double effectiveHz() {
        return effectiveHz;
    }

    int tap() {
        return tap;
    }

    double modulation() {
        return modulation;
    }

    /** Running its own grid this tick (set by {@link #begin}). */
    boolean isForming() {
        return forming;
    }

    /** L1's waveform angle, degrees, at the start of the current tick. */
    double angle() {
        return angle;
    }

    /** L2 lags L1 by 120 degrees and L3 by 240 (ABC); ACB swaps them. */
    static double[] offsets(boolean acb) {
        return acb ? new double[]{0, -240, -120} : new double[]{0, -120, -240};
    }

    /** Start of a game tick: decide the mode and set every leg and the DC port for its micro-ticks. */
    void begin(int microTicks) {
        this.microTicks = Math.max(1, microTicks);
        capHz = this.microTicks * 20.0 / 6.0;
        double dc = dcMean;
        active = logic.mayRun(enabled, tripped);
        peakLimit = logic.peakLimit();
        forming = active && grid.mode() == GridTie.Mode.FORM;
        following = active && grid.mode() == GridTie.Mode.FOLLOW;
        double dt = SECONDS_PER_TICK / this.microTicks;
        effectiveHz = following ? grid.reading().hz()
                : Math.max(MIN_HZ, Math.min(Math.min(MAX_HZ, frequency), capHz));
        dcPort.start(active);

        if (following) {
            ramp = 0;
            double[] off = offsets(grid.followReversed());
            double vPeak = Math.sqrt(2) * grid.reading().rms();
            double iPeak = grid.followPeakAmps(ratedAmps);
            for (int i = 0; i < 3; i++) {
                legs[i].follow(grid.followAngle() + off[i], grid.gridStep(), grid.followStep(), vPeak, iPeak, dt, this.microTicks);
            }
            modulation = vPeak > 0 && dc > 0 ? Math.min(1, 2 * vPeak / dc) : 0;
            return;
        }
        if (!forming) {
            ramp = 0;
            trim = 1.0;
            modulation = 0;
            logic.resetCurrentLoop();
            for (Leg leg : legs) {
                leg.open(this.microTicks);
            }
            return;
        }
        ramp = Math.min(1.0, ramp + 1.0 / SOFT_START_TICKS);
        double feedForward = setpoint > 0 ? setpoint * 2 * Math.sqrt(2) / dc : 1.0;
        modulation = Math.min(1.0, feedForward * trim) * ramp * logic.voltageScale();
        double step = 360.0 * effectiveHz / 20.0 / this.microTicks;
        double[] off = offsets(reversed);
        for (int i = 0; i < 3; i++) {
            legs[i].form(angle + off[i], step, modulation, dt, this.microTicks);
        }
    }

    /** End of a game tick: read the samples, protect, and run the grid logic. */
    void finish() {
        dcMean = dcPort.meanVolts();
        dcAmps = dcPort.meanAmps();
        angle = following ? grid.followAngle() : (angle + 360.0 * effectiveHz / 20.0) % 360.0;

        int sampled = Math.min(legs[0].samples, Math.min(legs[1].samples, legs[2].samples));
        GridSense.Reading reading = forming ? GridSense.Reading.NONE
                : GridSense.analyse(legs[0].terminal, legs[1].terminal, legs[2].terminal, sampled, microTicks);

        boolean output = forming || following;
        for (int k = 0; k < 3; k++) {
            lineVolts[k] = output ? Leg.rmsBetween(legs[k], legs[(k + 1) % 3]) : 0;
        }
        double total = 0, minPhase = Double.MAX_VALUE, worstAmps = 0, peak = 0, voltSum = 0;
        for (int i = 0; i < 3; i++) {
            Leg leg = legs[i];
            if (output && leg.samples > 0) {
                phaseVolts[i] = Math.sqrt(leg.sumV2 / leg.samples);
                phaseAmps[i] = Math.sqrt(leg.sumI2 / leg.samples);
                phaseWatts[i] = leg.sumVI / leg.samples;
                minPhase = Math.min(minPhase, phaseWatts[i]);
            } else {
                phaseVolts[i] = phaseAmps[i] = phaseWatts[i] = 0;
            }
            total += phaseWatts[i];
            voltSum += phaseVolts[i];
            worstAmps = Math.max(worstAmps, phaseAmps[i]);
            peak = Math.max(peak, leg.peakAmps);
            leg.gain = leg.samples > 0
                    ? Inverting.gain(Math.sqrt(leg.sumV2 / leg.samples), Math.sqrt(leg.sumI2 / leg.samples),
                    R_ON + leg.lOverDt, Math.max(1e-9, peakLimit))
                    : 0;
            leg.samples = 0;
        }
        acWatts = total;
        limited = active && peak >= 0.98 * peakLimit;

        if (logic.finish(active, dcMean, worstAmps, peak)) {
            trip(true);
            return;
        }
        if (!active) {
            grid.idle(reading);
            state = logic.standbyState(enabled, tripped);
            return;
        }
        boolean overloaded = logic.overloaded(worstAmps, limited);

        if (forming) {
            logic.currentLoop(worstAmps);
            // Slow trim of the modulation on the measured phase volts (cancels the filter's drop),
            // only once soft-started and only within what the DC allows.
            if (setpoint > 0 && ramp >= 1.0 && !overloaded && dcMean > 0) {
                double measured = voltSum / 3;
                double feedForward = setpoint * 2 * Math.sqrt(2) / dcMean;
                trim += TRIM_GAIN * (setpoint - measured) / setpoint;
                trim = Math.max(0.5, Math.min(Math.max(1.0, 1.0 / Math.max(1e-6, feedForward)), trim));
            }
            double wanted = modulation * TAPS;
            if (tapTimeout > 0) {
                tapTimeout--;
            } else if (Math.abs(wanted - tap) > 0.75) {
                tap = Math.max(0, Math.min(TAPS, tap + (wanted > tap ? 1 : -1)));
                tapTimeout = TAP_STEP_TICKS;
                tapSteps++;
            }
            state = overloaded ? InverterDevice.State.LIMIT : InverterDevice.State.RUNNING;
            grid.update(reading, microTicks, dcMean, setpoint, maxPower, capHz, override, overloaded,
                    minPhase == Double.MAX_VALUE ? 0 : minPhase, total);
            if (grid.mode() != GridTie.Mode.FORM) {
                state = InverterDevice.State.SYNCING;
            }
            return;
        }
        grid.update(reading, microTicks, dcMean, setpoint, maxPower, capHz, override, false, 0, 0);
        state = grid.mode() == GridTie.Mode.FOLLOW ? (overloaded ? InverterDevice.State.LIMIT : InverterDevice.State.GRID)
                : grid.note().isFault() ? InverterDevice.State.GRID_FAULT : InverterDevice.State.SYNCING;
    }

    private void trip(boolean shorted) {
        tripped = true;
        trips++;
        lastTripWasShort = shorted;
        state = InverterDevice.State.TRIPPED;
    }

    /** Restores what a reload needs: where the waveform was, the DC it last saw, the tap shown. */
    void read(double angle, double dcMean, int tap) {
        this.angle = angle;
        this.dcMean = dcMean;
        this.tap = Math.max(0, Math.min(TAPS, tap));
    }

    /**
     * One bridge leg + its filter, phase pin to Neutral, connected so that
     * {@link CeeSignConvention#across} is {@code V(phase) - V(neutral)}. Each micro-tick it is the
     * backward-Euler companion of {@code e - v = R i + L di/dt}: a Norton source of
     * {@code (e + (L/dt) i_prev) / (R + L/dt)} behind {@code R + L/dt}.
     *
     * <p>{@link #start} is a plain fixed sine EMF behind {@link #R_ON} with no inductor and no DC
     * bus, kept for the solver tests (a stiff grid to rectify or to follow).</p>
     */
    final class Leg extends MicroTickingElectricalProperties {
        private static final int OPEN = 0, SINE = 1, FORM = 2, FOLLOW = 3;
        private int mode = OPEN;
        private double startAngle, step, amplitude, iPeakRef, lOverDt;
        /** Inductor current at the last micro-tick (also the leg's output current). */
        double inductorAmps;
        /** This micro-tick's duty, and the duty / current of the last solved one (what the DC port draws on). */
        private double dutyNow;
        double dutyDone, ampsDone;
        double sumV2, sumI2, sumVI, peakAmps;
        int samples;
        double[] terminal = new double[32];
        /** Following: the grid step for the voltage prediction is {@link #step}; the current reference's is this. */
        private double refStep;
        /** Following: the voltage predicted this micro-tick, and how far the last measurement was off its sine. */
        private double predicted, predictionError;
        /** Terminal volts at the last solved micro-tick, and the drive {@code e + (L/dt) i} that made them. */
        private double voltsDone, driveDone, driveNow;
        /** The load's divider gain seen through the filter, from the last tick ({@link Inverting#gain}). */
        double gain;

        private void reset(int microTicks) {
            if (terminal.length < microTicks) {
                terminal = new double[microTicks];
            }
            sumV2 = sumI2 = sumVI = peakAmps = 0;
            samples = 0;
        }

        void open(int microTicks) {
            reset(microTicks);
            mode = OPEN;
            inductorAmps = 0;
        }

        /** Tests: a fixed sine EMF of {@code peak} volts behind {@link #R_ON}. */
        void start(double startAngle, double step, double peak, int microTicks) {
            reset(microTicks);
            mode = SINE;
            this.startAngle = startAngle;
            this.step = step;
            this.amplitude = peak;
            this.lOverDt = 0;
        }

        void form(double startAngle, double step, double modulation, double dt, int microTicks) {
            reset(microTicks);
            mode = FORM;
            this.startAngle = startAngle;
            this.step = step;
            this.amplitude = modulation;
            this.lOverDt = L_FILTER / dt;
        }

        /**
         * @param startAngle where the grid's sine (and the current reference) starts this tick
         * @param gridStep   the grid's measured step per micro-tick: predicts its voltage
         * @param refStep    the current reference's step: the grid's plus the anti-islanding drift
         */
        void follow(double startAngle, double gridStep, double refStep, double gridPeak, double currentPeak, double dt,
                    int microTicks) {
            if (mode != FOLLOW) {
                predictionError = 0;
            }
            reset(microTicks);
            mode = FOLLOW;
            this.startAngle = startAngle;
            this.step = gridStep;
            this.refStep = refStep;
            this.amplitude = gridPeak;
            this.iPeakRef = currentPeak;
            this.lOverDt = L_FILTER / dt;
        }

        @Override
        public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
            double s = Math.sin(Math.toRadians(startAngle + step * microTick));
            double vdc = Math.max(0, dcPort.voltsDone);
            double emf;
            switch (mode) {
                case SINE -> emf = amplitude * s;
                case FORM -> emf = 0.5 * amplitude * vdc * s;
                case FOLLOW -> {
                    // Deadbeat current control through the filter: the EMF that makes the inductor
                    // current reach the reference if the grid's voltage is as predicted (its sine,
                    // plus how far the last micro-tick's measurement was off it).
                    // A current-controlled bridge limits its reference.
                    double iRef = Math.max(-peakLimit, Math.min(peakLimit,
                            iPeakRef * Math.sin(Math.toRadians(startAngle + refStep * microTick))));
                    predicted = amplitude * s + predictionError;
                    emf = predicted + R_ON * iRef + lOverDt * (iRef - inductorAmps);
                }
                default -> emf = 0;
            }
            if (mode == FORM) {
                // A voltage-controlled bridge: the control card's cycle-by-cycle current limit.
                emf = Inverting.limitEmf(emf, voltsDone, driveDone, inductorAmps, R_ON, lOverDt, gain, peakLimit);
            }
            if (mode == FORM || mode == FOLLOW) {
                // Then what the DC bus can give.
                emf = Math.max(-vdc / 2, Math.min(vdc / 2, emf));
            }
            if (mode == OPEN) {
                resistance = R_OPEN;
                currentSource = 0;
                dutyNow = 0;
                return;
            }
            double r = R_ON + lOverDt;
            resistance = r;
            driveNow = emf + lOverDt * inductorAmps;
            currentSource = driveNow / r;
            dutyNow = mode == SINE || vdc <= 0 ? 0 : emf / vdc;
        }

        @Override
        public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
            double vd = CeeSignConvention.across(allVoltages, n1, n2, microTick, totalMicroTicks);
            double current = currentSource - vd / resistance;
            if (!Double.isFinite(vd) || !Double.isFinite(current)) {
                return;
            }
            inductorAmps = mode == OPEN ? 0 : current;
            voltsDone = vd;
            driveDone = driveNow;
            if (mode == FOLLOW) {
                predictionError = vd - (predicted - predictionError);
            }
            dutyDone = dutyNow;
            ampsDone = inductorAmps;
            if (samples < terminal.length) {
                terminal[samples] = vd;
            }
            sumV2 += vd * vd;
            sumI2 += current * current;
            sumVI += current * vd;
            peakAmps = Math.max(peakAmps, Math.abs(current));
            samples++;
        }

        /** RMS of the difference between two legs' terminal volts over this tick's micro-ticks. */
        static double rmsBetween(Leg a, Leg b) {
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
    }

    /**
     * The bridge's DC side, DC+ to DC-, connected so that {@link CeeSignConvention#across} is
     * {@code V(DC+) - V(DC-)}: a current sink of {@code sum(d_k i_k)} (the legs' last solved duty
     * and current) plus the control board's {@link #AUX_WATTS}, across {@link #R_OPEN}. Always
     * connected, so the DC input is measured even while off.
     */
    final class DcPort extends MicroTickingElectricalProperties {
        private boolean on;
        /** DC volts at the last solved micro-tick (what the legs modulate). */
        double voltsDone;
        private double sumV, sumI;
        private int samples;

        void start(boolean on) {
            this.on = on;
            sumV = sumI = 0;
            samples = 0;
        }

        @Override
        public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
            double drawn = 0;
            if (on) {
                for (Leg leg : legs) {
                    drawn += leg.dutyDone * leg.ampsDone;
                }
                drawn += AUX_WATTS / Math.max(MIN_DC, voltsDone);
            }
            resistance = R_OPEN;
            currentSource = -drawn;
        }

        @Override
        public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
            double v = CeeSignConvention.across(allVoltages, n1, n2, microTick, totalMicroTicks);
            if (!Double.isFinite(v)) {
                return;
            }
            voltsDone = v;
            sumV += v;
            sumI += -currentSource + v / resistance;
            samples++;
        }

        double meanVolts() {
            return samples == 0 ? voltsDone : sumV / samples;
        }

        double meanAmps() {
            return samples == 0 ? 0 : sumI / samples;
        }
    }
}
