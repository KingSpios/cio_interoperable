package com.cio.createinteroperable.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link GridCouplerLink} on linear stand-ins for both grids, stepped the way the block entity drives
 * it, with the game's real lag: the block entity sees this tick's PG solve and the CEE solve that
 * finished at the end of the previous tick. The diode is an exact ideal diode inside the PG solve, as
 * Power Grid's junction is solved inside its tick. The real solvers (PG 0.6.2, CEE 1.2.0-132) were
 * checked separately with the same order; these tests pin the maths so it cannot drift.
 */
class GridCouplerLinkTest {

    /**
     * Current from the supplier into the coupler, from the coupler into the receiver, both powers, PG
     * peak, and the first tick the block entity's runaway check would have tripped (-1 = never).
     */
    private record Result(double iSupplier, double iReceiver, double pPg, double pCee, double peakPg, int runawayTick) {
    }

    private static final class Sides {
        double pgE, pgR, ceeE, ceeR;

        Sides(double pgE, double pgR, double ceeE, double ceeR) {
            this.pgE = pgE;
            this.pgR = pgR;
            this.ceeE = ceeE;
            this.ceeR = ceeR;
        }
    }

    interface Script {
        void at(int tick, Sides sides);
    }

    /**
     * @param pgToCee true: PG supplies, CEE receives (forward diode); false: CEE supplies, PG receives
     */
    private static Result run(boolean pgToCee, Sides sides, int ticks, Script script) {
        double pgEmf = 0, pgRes = GridCouplerLink.SENSE, ceeEmf = 0, ceeRes = GridCouplerLink.SENSE;
        double[] vCee = {sides.ceeE};
        double[] iCee = {0};
        GridCouplerLink.Impedance impedance = new GridCouplerLink.Impedance();
        GridCouplerLink.Runaway runAmps = new GridCouplerLink.Runaway(0.5), runVolts = new GridCouplerLink.Runaway(5.0);
        int runawayTick = -1;
        double iPg = 0, vPg = 0, peak = 0, iC = 0, vC = 0;
        for (int t = 0; t < ticks; t++) {
            if (script != null)
                script.at(t, sides);
            // CEE solve (drive from the previous block-entity tick); published at the end of the tick
            iC = (ceeEmf - sides.ceeE) / (ceeRes + sides.ceeR);
            vC = ceeEmf - ceeRes * iC;
            // PG solve with the diode in series, only once the link is closed
            iPg = (sides.pgE - pgEmf) / (sides.pgR + pgRes);
            if (pgRes < GridCouplerLink.SENSE && (pgToCee ? iPg < 0 : iPg > 0))
                iPg = 0;
            vPg = pgEmf + pgRes * iPg;
            if (t > 0)
                peak = Math.max(peak, Math.abs(iPg));
            // block-entity tick: this PG solve, last tick's CEE solve
            double rho = pgToCee ? impedance.update(vCee[0], iCee[0]) : impedance.update(vPg, -iPg);
            GridCouplerLink.Drive d = GridCouplerLink.wave(rho, vPg, iPg, vCee, iCee);
            boolean ampsRunaway = runAmps.update(iCee[0]), voltsRunaway = runVolts.update(vCee[0]);
            if ((ampsRunaway || voltsRunaway) && runawayTick < 0)
                runawayTick = t;
            pgEmf = d.pgEmf();
            pgRes = d.pgResistance();
            ceeEmf = d.ceeEmf();
            ceeRes = d.ceeResistance();
            vCee = new double[]{vC};
            iCee = new double[]{iC};
        }
        double iSupplier = pgToCee ? iPg : -iC;
        double iReceiver = pgToCee ? iC : -iPg;
        return new Result(iSupplier, iReceiver, vPg * iPg, vC * iC, peak, runawayTick);
    }

    private static Result run(boolean pgToCee, double pgE, double pgR, double ceeE, double ceeR, int ticks) {
        return run(pgToCee, new Sides(pgE, pgR, ceeE, ceeR), ticks, null);
    }

    /** What the open tap lets through: the voltage across 1 MOhm, the same as Off. */
    private static final double OPEN_LEAK = 1e-3;

    @Test
    void stiffSourceIntoBatteryCarriesTheWireCurrent() {
        Result r = run(true, 300, 0.02, 244, 1.1, 200);
        double wire = (300 - 244) / (0.02 + 1.1);
        assertEquals(wire, r.iReceiver(), 1e-6);
        assertEquals(r.iSupplier(), r.iReceiver(), 1e-6, "same current on both sides");
        assertEquals(r.pPg(), r.pCee(), 1e-3, "power in = power out");
    }

    @Test
    void softSourceSuchAsSolarSettlesWithoutChatter() {
        for (double soft : new double[]{2.6, 12.5, 50}) {
            Result r = run(true, 300, soft, 244, 1.1, 300);
            assertEquals((300 - 244) / (soft + 1.1), r.iReceiver(), 1e-6, "source " + soft + " ohm");
        }
    }

    @Test
    void forwardBlocksWhenTheBatteryIsHigher() {
        Result r = run(true, 230, 0.02, 244, 1.1, 200);
        assertEquals(0, r.iReceiver(), OPEN_LEAK);
        assertEquals(0, r.iSupplier(), OPEN_LEAK);
    }

    @Test
    void reverseCarriesBatteryIntoPgLoad() {
        Result r = run(false, 0, 20, 244, 1.1, 200);
        assertEquals(244 / (20 + 1.1), r.iReceiver(), 1e-6);
        assertEquals(r.iSupplier(), r.iReceiver(), 1e-6);
    }

    @Test
    void reverseBlocksAPgSourceAboveTheBattery() {
        Result r = run(false, 260, 0.5, 244, 1.1, 200);
        assertEquals(0, r.iReceiver(), OPEN_LEAK);
    }

    @Test
    void settlesForAnyLoadWithoutChasingItsTail() {
        for (double load : new double[]{0.05, 0.5, 2, 20, 200, 5000}) {
            Result r = run(true, 120, 0.3, 0, load, 200);
            assertEquals(120 / (0.3 + load), r.iReceiver(), 1e-6 * Math.max(1, 120 / load), "load " + load);
        }
    }

    @Test
    void closingDoesNotKickTheSource() {
        // 120 V into a 5 kOhm CEE load: the supplier must never see the dead far side as a short.
        Result r = run(true, 120, 0.3, 0, 5000, 200);
        assertEquals(120 / 5000.3, r.iReceiver(), 1e-9);
        assertTrue(r.peakPg() < 2 * 120 / 5000.3, "PG peak " + r.peakPg());
    }

    @Test
    void lampGoesDarkTheTickItsSourceStops() {
        Sides s = new Sides(120, 0.3, 0, 5000);
        Result r = run(true, s, 305, (t, sides) -> sides.pgE = t >= 300 ? 0 : 120);
        assertEquals(0, r.iReceiver(), 1e-9);
    }

    @Test
    void duskNeverBackFeedsThePanel() {
        Sides s = new Sides(262, 12.5, 244, 1.1);
        double[] lowest = {0};
        run(true, s, 1000, (t, sides) -> sides.pgE = 262 * Math.max(0, 1 - Math.max(0, t - 100) / 800.0));
        for (int end = 150; end <= 1000; end += 50) {
            Sides q = new Sides(262, 12.5, 244, 1.1);
            Result r = run(true, q, end, (t, sides) -> sides.pgE = 262 * Math.max(0, 1 - Math.max(0, t - 100) / 800.0));
            lowest[0] = Math.min(lowest[0], r.iReceiver());
        }
        assertTrue(lowest[0] > -OPEN_LEAK, "lowest current into the bank " + lowest[0]);
    }

    @Test
    void impedanceFollowsTheReceiverAndStartsOpen() {
        GridCouplerLink.Impedance z = new GridCouplerLink.Impedance();
        assertEquals(GridCouplerLink.SENSE, z.rho());
        double rho = 0;
        for (int t = 0; t < 40; t++)
            rho = z.update(120, 120 / 5000.0);          // a 5 kOhm lamp
        assertEquals(5000, rho, 1e-9);
        z.reset();
        z.update(245.0, 1.0);
        rho = z.update(246.1, 2.0);                     // a battery: 1.1 ohm incremental, ~123 ohm apparent
        for (int t = 0; t < 40; t++)
            rho = z.update(246.1, 2.0);
        assertEquals(1.1, rho, 1e-9);
    }

    @Test
    void acValueIsSignedForSlowAndRmsForFastAc() {
        assertEquals(-5.0, GridCouplerLink.acValue(new double[]{-5, -5, -5}), 1e-12);
        double[] sine = new double[8];
        for (int k = 0; k < 8; k++)
            sine[k] = 325 * Math.sin(2 * Math.PI * 2.5 * k / 8);
        assertTrue(GridCouplerLink.crossesWithin(sine));
        assertEquals(GridCouplerLink.rms(sine), GridCouplerLink.acValue(sine), 1e-12);
        assertTrue(GridCouplerLink.acValue(sine) > 0);
    }

    @Test
    void trackerSeesFastAcAtOnce() {
        GridCouplerLink.AcTracker t = new GridCouplerLink.AcTracker();
        t.update(new double[]{100, 200, -150, -300, 50, 300, -10, -200});
        assertTrue(t.isAc(2));
    }

    @Test
    void trackerFollowsSlowAcAndLetsGo() {
        GridCouplerLink.AcTracker t = new GridCouplerLink.AcTracker();
        int firstReversal = -1, secondReversal = -1;
        for (int tick = 0; tick < 40; tick++) {        // 1 Hz at 20 ticks per second, one sample per tick
            t.update(new double[]{325 * Math.sin(2 * Math.PI * (tick + 0.5) / 20)});
            if (firstReversal < 0 && t.isAc(1))
                firstReversal = tick;
            if (secondReversal < 0 && t.isAc(2))
                secondReversal = tick;
        }
        assertEquals(10, firstReversal, "first reversal half a cycle in");
        assertEquals(20, secondReversal, "second reversal a full cycle in");
        for (int tick = 40; tick < 60; tick++) {       // AC keeps going: stays AC through every half-cycle
            t.update(new double[]{325 * Math.sin(2 * Math.PI * (tick + 0.5) / 20)});
            assertTrue(t.isAc(1), "tick " + tick);
        }
        for (int tick = 0; tick < 25; tick++)          // the line goes DC: lets go after twice the half-period
            t.update(new double[]{200});
        assertFalse(t.isAc(1));
    }

    @Test
    void dcNeverTripsAndOnePolarityFlipIsNotAc() {
        GridCouplerLink.AcTracker t = new GridCouplerLink.AcTracker();
        for (int tick = 0; tick < 100; tick++)
            t.update(new double[]{244, 244.1, 243.9});
        assertFalse(t.isAc(1));
        t.update(new double[]{-244});                  // battery wired the other way round
        for (int tick = 0; tick < 100; tick++) {
            t.update(new double[]{-244});
            assertFalse(t.isAc(2), "a single flip must never trip");
        }
    }

    @Test
    void passiveSidesNeverTripAsRunaway() {
        assertEquals(-1, run(true, 300, 0.02, 244, 1.1, 400).runawayTick());
        for (double soft : new double[]{2.6, 12.5, 50})
            assertEquals(-1, run(true, 300, soft, 244, 1.1, 400).runawayTick(), "source " + soft);
        for (double load : new double[]{0.05, 0.5, 2, 20, 200, 5000})
            assertEquals(-1, run(true, 120, 0.3, 0, load, 400).runawayTick(), "load " + load);
        assertEquals(-1, run(false, 0, 20, 244, 1.1, 400).runawayTick());
        assertEquals(-1, run(true, 230, 0.02, 244, 1.1, 400).runawayTick());
        assertEquals(-1, run(false, 260, 0.5, 244, 1.1, 400).runawayTick());
    }

    @Test
    void negativeResistanceReceiverTripsBeforeItGrows() {
        // What CEE 1.2 dev's optimizer makes of accumulators behind a Voltage Regulator (measured: 244 V
        // behind -0.52 ohm). No exchange can hold it; the swings grow until the coupler trips.
        Result r = run(true, 300, 2.6, 244, -0.52, 300);
        assertTrue(r.runawayTick() >= 0, "must trip");
        assertTrue(r.runawayTick() < 120, "trips within a few seconds, tick " + r.runawayTick());
    }

    @Test
    void runawayCountsOnlyGrowingSwings() {
        GridCouplerLink.Runaway ramp = new GridCouplerLink.Runaway(0.5);
        for (int t = 0; t < 40; t++)                     // soft start: doubling every tick, no turning point
            assertFalse(ramp.update(Math.pow(2, t / 2.0)));

        GridCouplerLink.Runaway damped = new GridCouplerLink.Runaway(0.5);
        for (int t = 0; t < 200; t++)                    // a settling link: swings shrink
            assertFalse(damped.update(50 + 40 * Math.pow(0.8, t) * Math.cos(Math.PI * t / 3)));

        GridCouplerLink.Runaway bounded = new GridCouplerLink.Runaway(0.5);
        for (int t = 0; t < 400; t++)                    // a motor's load steps: a cycle that keeps its size
            assertFalse(bounded.update(10 + ((t / 4) % 2 == 0 ? 2 : -2)));

        GridCouplerLink.Runaway growing = new GridCouplerLink.Runaway(0.5);
        boolean tripped = false;
        for (int t = 0; t < 60 && !tripped; t++)
            tripped = growing.update(1.5 * Math.pow(1.5, t) * Math.cos(Math.PI * t / 3));
        assertTrue(tripped, "growing swings trip");

        GridCouplerLink.Runaway tiny = new GridCouplerLink.Runaway(0.5);
        for (int t = 0; t < 30; t++)                     // growing but still below the floor
            assertFalse(tiny.update(1e-6 * Math.pow(1.5, t) * Math.cos(Math.PI * t)));
    }

    @Test
    void startUpFromZeroIsNotAReversal() {
        GridCouplerLink.AcTracker t = new GridCouplerLink.AcTracker();
        t.update(new double[]{0, 0, 0, 1e-6});
        t.update(new double[]{50, 120, 244});
        assertFalse(t.isAc(1));
    }
}
