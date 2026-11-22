package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The inverter's averaged bridge ({@link InverterCore}) on CEE's own solver, on both of CEE's
 * source conventions (1.1 native, 1.2 dev emulated): the voltage ceiling a bridge has, the DC side
 * drawing exactly the AC power plus the real losses, protection in amps.
 */
class InverterBridgeSolveTest {
    private static final double HZ = 50.0;
    private final boolean saved = CeeSignConvention.n1Positive;

    @AfterEach
    void restore() {
        CeeSignConvention.n1Positive = saved;
    }

    /** Totals over a run, for the energy balance. */
    private static final class Run {
        double dcIn, acOut, losses, ticks;
        double phaseRms, lineRms;
    }

    /**
     * Forms its own grid into a star load of {@code loadOhms} per phase (0 = none) from a battery,
     * {@code ticks} game ticks; the last {@code measure} are totalled.
     */
    private static Run form(boolean dev, InverterCore core, double dcVolts, double loadOhms, int ticks, int measure) {
        Run run = new Run();
        for (int t = 0; t < ticks; t++) {
            SolveHarness h = new SolveHarness(dev);
            core.begin(SolveHarness.MICRO_TICKS);
            InWorldNode[] pins = SolveHarness.wireInverter(h, core, 0, dcVolts, 0.01);
            InWorldNode loadStar = SolveHarness.node(9, 20);
            if (loadOhms > 0) {
                for (int i = 0; i < 3; i++) {
                    h.resistor(pins[i], loadStar, loadOhms);
                }
            }
            double[] all = h.solve();
            core.finish();
            if (t >= ticks - measure) {
                run.dcIn += core.dcVolts() * core.dcAmps;
                run.acOut += core.acWatts;
                for (double a : core.phaseAmps) {
                    run.losses += a * a * InverterCore.R_ON;
                }
                run.losses += core.state == InverterDevice.State.TRIPPED ? 0 : InverterCore.AUX_WATTS;
                run.ticks++;
                run.phaseRms = (core.phaseVolts[0] + core.phaseVolts[1] + core.phaseVolts[2]) / 3;
                run.lineRms = SolveHarness.rms(all, h.index(pins[0]), h.index(pins[1]));
            }
        }
        return run;
    }

    private static InverterCore forming(double setpoint) {
        InverterCore core = new InverterCore(InverterDevice.CEE_STYLE_MAX_POWER, 1);
        core.enabled = true;
        core.override = true; // straight to forming, no listening window
        core.setpoint = setpoint;
        core.frequency = HZ;
        return core;
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void fullModulationGivesAQuarterOfTheDcTimesRootTwoPerPhase(boolean dev) {
        InverterCore core = forming(0);
        Run run = form(dev, core, 1000, 0, 40, 1);
        double ceiling = InverterCore.maxPhaseRms(1000);
        System.out.printf("dev=%s: 1000 V DC, no load, full modulation: %.1f V per phase (ceiling %.1f), %.1f V between phases%n",
                dev, run.phaseRms, ceiling, run.lineRms);
        assertEquals(353.6, ceiling, 0.1, "Vdc / (2 sqrt 2)");
        assertEquals(ceiling, run.phaseRms, 0.01 * ceiling, "a bridge's phase can't exceed half its DC at the peak");
        assertEquals(Math.sqrt(3) * ceiling, run.lineRms, 0.02 * Math.sqrt(3) * ceiling, "between phases sqrt 3 times");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void holdsASetpointUnderLoadAndCantExceedTheCeiling(boolean dev) {
        InverterCore core = forming(230);
        Run run = form(dev, core, 1000, 100, 80, 1);
        System.out.printf("dev=%s: setpoint 230 V, 100 ohm load: %.1f V per phase, modulation %.3f%n", dev, run.phaseRms, core.modulation());
        assertEquals(230, run.phaseRms, 2.5, "the trim cancels the filter's drop");

        InverterCore high = forming(500);
        Run sat = form(dev, high, 1000, 0, 60, 1);
        System.out.printf("dev=%s: setpoint 500 V from 1000 V DC: %.1f V (modulation %.3f)%n", dev, sat.phaseRms, high.modulation());
        assertEquals(InverterCore.maxPhaseRms(1000), sat.phaseRms, 4, "asks for more than the DC allows: gets the ceiling");
        assertTrue(high.modulation() <= 1.0 + 1e-9);
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void theDcSideDrawsTheAcPowerPlusTheRealLosses(boolean dev) {
        InverterCore core = forming(0);
        Run run = form(dev, core, 2000, 200, 60, 40);
        double dcIn = run.dcIn / run.ticks, acOut = run.acOut / run.ticks, losses = run.losses / run.ticks;
        double mismatch = (dcIn - acOut - losses) / dcIn;
        System.out.printf("dev=%s: DC in %.0f W = AC out %.0f W + losses %.0f W, mismatch %.3f %%%n",
                dev, dcIn, acOut, losses, 100 * mismatch);
        assertTrue(acOut > 5000 && core.state == InverterDevice.State.RUNNING, "real power delivered, within the rating");
        assertEquals(0, mismatch, 0.01, "energy balances to within the one-micro-tick coupling");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void powerPushedBackChargesTheDcSide(boolean dev) {
        // Two inverters on one bus: B forms at a slightly higher voltage than A; A takes power in.
        InverterCore a = forming(200), b = forming(215);
        double aDc = 0, bDc = 0;
        for (int t = 0; t < 60; t++) {
            SolveHarness h = new SolveHarness(dev);
            a.begin(SolveHarness.MICRO_TICKS);
            b.begin(SolveHarness.MICRO_TICKS);
            InWorldNode[] pa = SolveHarness.wireInverter(h, a, 0, 1000, 0.01);
            InWorldNode[] pb = SolveHarness.wireInverter(h, b, 40, 1000, 0.01);
            for (int i = 0; i < 3; i++) {
                h.resistor(pa[i], pb[i], 2.0);
            }
            h.resistor(pa[3], pb[3], 0.01);
            h.solve();
            a.finish();
            b.finish();
            aDc = a.dcVolts() * a.dcAmps;
            bDc = b.dcVolts() * b.dcAmps;
        }
        System.out.printf("dev=%s: A (200 V) DC %.0f W [%s], B (215 V) DC %.0f W [%s]%n", dev, aDc, a.state, bDc, b.state);
        assertTrue(a.acWatts < 0 && aDc < 0 || a.state == InverterDevice.State.TRIPPED,
                "power flowing into a bridge goes back to its DC side (or it trips): nothing vanishes");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void ratedInAmpsTripsOnOverloadAndAtOnceOnAShort(boolean dev) {
        assertEquals(4.714, InverterCore.ratedAmps(20000), 0.001, "20 kW at full output from 4000 V");
        // About twice the rated current: 230 V per phase into 24 ohms is 9.6 A.
        InverterCore over = forming(230);
        int trippedAt = -1;
        for (int t = 0; t < 120 && trippedAt < 0; t++) {
            form(dev, over, 1000, 24, 1, 1);
            if (over.state == InverterDevice.State.TRIPPED) {
                trippedAt = t;
            }
        }
        System.out.printf("dev=%s: ~2x overload tripped after %d ticks (short? %s)%n", dev, trippedAt, over.lastTripWasShort);
        assertTrue(trippedAt > 20 && trippedAt < 60, "I^2 t: about a second at twice the current, after the soft start");
        assertTrue(!over.lastTripWasShort);

        InverterCore shorted = forming(0);
        int shortAt = -1;
        for (int t = 0; t < 40 && shortAt < 0; t++) {
            form(dev, shorted, 1000, 0.5, 1, 1);
            if (shorted.state == InverterDevice.State.TRIPPED) {
                shortAt = t;
            }
        }
        System.out.printf("dev=%s: 0.5 ohm short tripped after %d ticks (short? %s)%n", dev, shortAt, shorted.lastTripWasShort);
        assertTrue(shortAt >= 0 && shortAt < 5 && shorted.lastTripWasShort, "a short trips at once on the peak current");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void overrideOnALiveGridTripsInsteadOfFightingForever(boolean dev) {
        InverterCore inverter = forming(230);
        InverterCore spare = new InverterCore(20000, 2);
        double angle = 37;
        int trippedAt = -1;
        for (int t = 0; t < 100 && trippedAt < 0; t++) {
            SolveHarness h = new SolveHarness(dev);
            inverter.begin(SolveHarness.MICRO_TICKS);
            InWorldNode[] inv = SolveHarness.wireInverter(h, inverter, 0, 1000, 0.01);
            InWorldNode[] grid = SolveHarness.wireSineGrid(h, spare.legs, 40, 230, 50.5, angle, false);
            for (int i = 0; i < 3; i++) {
                h.resistor(inv[i], grid[i], 0.5);
            }
            h.solve();
            inverter.finish();
            angle = (angle + 360.0 * 50.5 / 20.0) % 360.0;
            if (inverter.state == InverterDevice.State.TRIPPED) {
                trippedAt = t;
            }
        }
        System.out.printf("dev=%s: override out of step with a live grid tripped after %d ticks (short? %s)%n",
                dev, trippedAt, inverter.lastTripWasShort);
        assertTrue(trippedAt >= 0, "two voltage sources out of step: the current protection ends it");
    }
}
