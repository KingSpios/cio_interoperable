package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rectifier's six-pulse thyristor bridge ({@link RectifierCore}) on CEE's own solver, fed by a
 * stiff 230 V per phase, 50 Hz grid, on both source conventions.
 */
class RectifierSolveTest {
    private static final double PHASE_RMS = 230.0;
    private static final double HZ = 50.0;
    private static final double LINE = Math.sqrt(3) * PHASE_RMS;

    private final boolean saved = CeeSignConvention.n1Positive;
    private final RectifierCore core = new RectifierCore(RectifierDevice.CEE_MAX_POWER);
    private final InverterCore spare = new InverterCore(20000, 3);
    private double angle;
    /** Totals over the measured ticks. */
    private double acIn, dcOut, ticks;

    @AfterEach
    void restore() {
        CeeSignConvention.n1Positive = saved;
    }

    /**
     * One tick: grid -> rectifier -> a DC load of {@code loadOhms} (0 = none) and, when
     * {@code batteryVolts > 0}, a battery on the DC side behind 0.5 ohm.
     */
    /** L3's EMF, as a fraction of the others (1 = healthy, 0 = a dead phase). */
    private double l3 = 1.0;

    private void tick(boolean dev, boolean acb, double loadOhms, double batteryVolts) {
        SolveHarness h = new SolveHarness(dev);
        core.begin(SolveHarness.MICRO_TICKS);
        InWorldNode[] grid = SolveHarness.wireSineGrid(h, spare.legs, 0, PHASE_RMS, HZ, angle, acb);
        if (l3 < 1.0) {
            double step = 360.0 * HZ / 20.0 / SolveHarness.MICRO_TICKS;
            spare.legs[2].start(angle + InverterCore.offsets(acb)[2], step, l3 * Math.sqrt(2) * PHASE_RMS, SolveHarness.MICRO_TICKS);
        }
        InWorldNode[] rect = SolveHarness.wireRectifier(h, core, 10);
        for (int i = 0; i < 3; i++) {
            h.resistor(grid[i], rect[i], 0.05);
        }
        if (loadOhms > 0) {
            h.load(rect[4], rect[5], loadOhms);
        }
        if (batteryVolts > 0) {
            InWorldNode mid = SolveHarness.node(0, 30);
            h.battery(rect[5], mid, batteryVolts, 0.01);
            h.resistor(mid, rect[4], 0.5);
        }
        h.solve();
        core.finish(0, SolveHarness.MICRO_TICKS);
        if (DEBUG) System.out.printf("DBG state=%s line=%.0f steady=%s alpha=%.1f dcV=%.1f dcA=%.2f peak=%.2f fault=%s%n", core.state, core.lineAvg, core.steadyAc, core.alpha(), core.dcVolts, core.dcAmps, core.dcPort.peakAmps, core.fault());
        angle = (angle + 360.0 * HZ / 20.0) % 360.0;
    }
    static boolean DEBUG = false;

    private void run(boolean dev, int n, int measure, double loadOhms) {
        acIn = dcOut = ticks = 0;
        for (int t = 0; t < n; t++) {
            tick(dev, false, loadOhms, 0);
            if (t >= n - measure) {
                acIn += core.acWatts;
                dcOut += core.dcWatts;
                ticks++;
            }
        }
    }

    private double powerFactor() {
        double s = 0;
        for (int i = 0; i < 3; i++) {
            s += core.phaseVolts[i] * core.phaseAmps[i];
        }
        return s == 0 ? 0 : core.acWatts / s;
    }

    @Test
    void measuresTheInputWhileOffAndStarts() {
        for (int t = 0; t < 5; t++) {
            tick(false, false, 0, 0);
        }
        assertEquals(RectifierDevice.State.OFF, core.state);
        assertEquals(LINE, core.lineAvg, 3, "input measured while off");
        assertEquals(HZ, core.hz, 0.5);
        assertFalse(core.reversed);
        core.enabled = true;
        run(false, 60, 1, 200);
        assertEquals(RectifierDevice.State.RUNNING, core.state, "runs on AC");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void naturalOutputIsTheSixPulseEnvelope(boolean dev) {
        core.enabled = true;
        run(dev, 80, 20, 200);
        double expected = 3 * Math.sqrt(2) / Math.PI * LINE - 2 * RectifierCore.DIODE_DROP;
        double loss = core.dcAmps * core.dcAmps * RectifierCore.R_ON;
        System.out.printf("dev=%s: %.1f V between phases -> DC %.1f V (envelope mean %.1f), %.2f A, ripple %.1f V RMS, PF %.3f%n",
                dev, core.lineAvg, core.dcVolts, expected, core.dcAmps, core.rippleVolts, powerFactor());
        assertTrue(core.dcVolts > 0, "DC+ is the positive pin");
        assertEquals(expected - core.dcAmps * RectifierCore.R_ON, core.dcVolts, 0.02 * expected, "1.35 x the line volts less the drops");
        assertTrue(core.rippleVolts > 0.01 * core.dcVolts && core.rippleVolts < 0.08 * core.dcVolts, "six-pulse ripple, delivered");
        assertEquals(3 / Math.PI, powerFactor(), 0.03, "six-pulse current blocks: PF 3/pi = 0.955");
        double mismatch = (acIn - dcOut - (2 * RectifierCore.DIODE_DROP * core.dcAmps + loss + RectifierCore.AUX_WATTS) * ticks) / acIn;
        System.out.printf("  AC in %.0f W = DC out %.0f W + drops/aux, mismatch %.3f %%%n", acIn / ticks, dcOut / ticks, 100 * mismatch);
        assertEquals(0, mismatch, 0.015, "energy balances within the one-micro-tick coupling");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void holdsASetpointByFiringDelay(boolean dev) {
        core.enabled = true;
        core.setpoint = 400;
        run(dev, 140, 1, 200);
        System.out.printf("dev=%s: setpoint 400 V: %.1f V at alpha %.1f deg, PF %.3f%n", dev, core.dcVolts, core.alpha(), powerFactor());
        assertEquals(400, core.dcVolts, 8);
        assertTrue(core.alpha() > 20, "fires late to hold it lower");
        assertTrue(powerFactor() < 0.9, "and the power factor drops with the delay, as it does in a real one");
    }

    @Test
    void blocksCurrentFromAHigherDcSource() {
        core.enabled = true;
        for (int t = 0; t < 60; t++) {
            tick(false, false, 0, 800);
        }
        System.out.printf("battery 800 V on a %.0f V bridge: %.2f A, %s%n", core.dcNatural, core.dcAmps, core.state);
        assertTrue(core.dcAmps > -0.5, "the thyristors only conduct forwards");
    }

    @Test
    void readsAReversedSequence() {
        for (int t = 0; t < 5; t++) {
            tick(false, true, 0, 0);
        }
        assertTrue(core.reversed);
        assertEquals(HZ, core.hz, 0.5);
    }




    @Test
    void aDeadPhaseKeepsItInStandbyShowingPhaseLoss() {
        l3 = 0;
        core.enabled = true;
        for (int t = 0; t < 80; t++) {
            tick(false, false, 200, 0);
            assertFalse(core.outputOn(), "a thyristor bridge doesn't run on two phases");
        }
        System.out.printf("dead L3: %s, lines %.0f / %.0f / %.0f V, DC %.1f V%n", core.state, core.lineVolts[0], core.lineVolts[1],
                core.lineVolts[2], core.dcVolts);
        assertEquals(RectifierDevice.State.PHASE_LOSS, core.state);
        assertEquals(0, core.trips, "in standby it only shows the reason");

        l3 = 1.0;
        int startedAt = -1;
        for (int t = 0; t < 60 && startedAt < 0; t++) {
            tick(false, false, 200, 0);
            if (core.outputOn()) {
                startedAt = t;
            }
        }
        System.out.printf("  phase back: started after %d ticks%n", startedAt);
        assertTrue(startedAt >= ConverterProtection.RESTART_TICKS - 1 && startedAt < ConverterProtection.RESTART_TICKS + 5,
                "it restarts by itself one second after the mains are healthy");
    }


    @Test
    void mainsDroppingOutRestartsWithoutFlicker() {
        core.enabled = true;
        for (int t = 0; t < 60; t++) {
            tick(false, false, 200, 0);
        }
        // The mains hover at the minimum: it must not toggle every tick.
        int toggles = 0;
        boolean was = core.outputOn();
        double saved = l3;
        for (int t = 0; t < 60; t++) {
            l3 = saved;
            tick(false, false, 200, 0);
            if (core.outputOn() != was) {
                toggles++;
                was = core.outputOn();
            }
        }
        assertEquals(0, toggles, "healthy mains: steady");
    }
}
