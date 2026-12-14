package com.cio.createinteroperable.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@link GridCoupling} engine on linear stand-ins for both grids, stepped the way the block entity
 * drives it, with the game's real lag: the block entity sees this tick's PG solve (driven by what it set
 * last tick) and the CEE solve that finished at the end of the previous tick (driven by what it set two
 * ticks ago); each reading carries the drive behind it, as {@link PgCouplingPort} and
 * {@link InteroperableDevice} report it. The diode is an exact ideal diode inside the PG solve, as Power
 * Grid's junction is solved inside its tick. The real solvers (PG 0.6.2, CEE 1.2.0-132) were checked
 * separately with the same order; these tests pin the maths so it cannot drift.
 */
class GridCouplingTest {

    /**
     * Current from the supplier into the coupler, from the coupler into the receiver, both powers, PG
     * peak, the first tick the engine tripped (-1 = never), the largest port voltage and current before
     * that, and the receiver's port voltage at the end.
     */
    private record Result(double iSupplier, double iReceiver, double pPg, double pCee, double peakPg, int runawayTick,
                          double peakVolts, double peakAmps, double vReceiver) {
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
        GridCoupling engine = new GridCoupling();
        GridCoupling.Drive drive = GridCoupling.OPEN;
        GridCoupling.Step last = null;
        GridCoupling.CeeSide cee = new GridCoupling.CeeSide(new double[]{sides.ceeE}, new double[]{0}, 0, GridCoupling.SENSE);
        int runawayTick = -1;
        double iPg = 0, vPg = 0, peak = 0, iC = 0, vC = 0, peakVolts = 0, peakAmps = 0;
        for (int t = 0; t < ticks; t++) {
            if (script != null)
                script.at(t, sides);
            // CEE solve with the drive set last block-entity tick; published at the end of this tick
            double ceeEmf = drive.ceeEmf(), ceeRes = drive.ceeResistance();
            iC = (ceeEmf - sides.ceeE) / (ceeRes + sides.ceeR);
            vC = ceeEmf - ceeRes * iC;
            // PG solve with the same drive, the diode in series once a diode branch is closed
            double pgEmf = drive.pgEmf(), pgRes = drive.pgResistance();
            iPg = (sides.pgE - pgEmf) / (sides.pgR + pgRes);
            if (last != null && (last.forwardDiode() && iPg < 0 || last.reverseDiode() && iPg > 0))
                iPg = 0;
            vPg = pgEmf + pgRes * iPg;
            if (t > 0)
                peak = Math.max(peak, Math.abs(iPg));
            if (runawayTick < 0) {
                // at the terminals, outside the diode: what blocks on either side see (the coupler's inner
                // node floats at the far side's wave while the diode blocks, and no block is wired to it)
                peakVolts = Math.max(peakVolts, Math.max(Math.abs(vC), Math.abs(sides.pgE - sides.pgR * iPg)));
                peakAmps = Math.max(peakAmps, Math.max(Math.abs(iC), Math.abs(iPg)));
            }
            // block-entity tick: this PG solve, last tick's CEE solve; disarmed after a trip
            GridCoupling.Direction direction = runawayTick >= 0 ? GridCoupling.Direction.OFF
                    : pgToCee ? GridCoupling.Direction.PG_TO_CEE : GridCoupling.Direction.CEE_TO_PG;
            last = engine.tick(direction, new GridCoupling.PgSide(vPg, iPg, pgEmf, pgRes), cee);
            if (last.trip() != GridCoupling.Trip.NONE && runawayTick < 0)
                runawayTick = t;
            drive = last.drive();
            cee = new GridCoupling.CeeSide(new double[]{vC}, new double[]{iC}, ceeEmf, ceeRes);
        }
        double iSupplier = pgToCee ? iPg : -iC;
        double iReceiver = pgToCee ? iC : -iPg;
        return new Result(iSupplier, iReceiver, vPg * iPg, vC * iC, peak, runawayTick, peakVolts, peakAmps,
                pgToCee ? vC : vPg);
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
        GridCoupling.Impedance z = new GridCoupling.Impedance();
        assertEquals(GridCoupling.SENSE, z.rho());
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
        assertEquals(-5.0, GridCoupling.acValue(new double[]{-5, -5, -5}), 1e-12);
        double[] sine = new double[8];
        for (int k = 0; k < 8; k++)
            sine[k] = 325 * Math.sin(2 * Math.PI * 2.5 * k / 8);
        assertTrue(GridCoupling.crossesWithin(sine));
        assertEquals(GridCoupling.rms(sine), GridCoupling.acValue(sine), 1e-12);
        assertTrue(GridCoupling.acValue(sine) > 0);
    }

    @Test
    void trackerSeesFastAcAtOnce() {
        GridCoupling.AcTracker t = new GridCoupling.AcTracker();
        t.update(new double[]{100, 200, -150, -300, 50, 300, -10, -200});
        assertTrue(t.isAc(2));
    }

    @Test
    void trackerFollowsSlowAcAndLetsGo() {
        GridCoupling.AcTracker t = new GridCoupling.AcTracker();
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
        GridCoupling.AcTracker t = new GridCoupling.AcTracker();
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
        GridCoupling.Runaway ramp = new GridCoupling.Runaway(0.5);
        for (int t = 0; t < 40; t++)                     // soft start: doubling every tick, no turning point
            assertFalse(ramp.update(Math.pow(2, t / 2.0)));

        GridCoupling.Runaway damped = new GridCoupling.Runaway(0.5);
        for (int t = 0; t < 200; t++)                    // a settling link: swings shrink
            assertFalse(damped.update(50 + 40 * Math.pow(0.8, t) * Math.cos(Math.PI * t / 3)));

        GridCoupling.Runaway bounded = new GridCoupling.Runaway(0.5);
        for (int t = 0; t < 400; t++)                    // a motor's load steps: a cycle that keeps its size
            assertFalse(bounded.update(10 + ((t / 4) % 2 == 0 ? 2 : -2)));

        GridCoupling.Runaway growing = new GridCoupling.Runaway(0.5);
        boolean tripped = false;
        for (int t = 0; t < 60 && !tripped; t++)
            tripped = growing.update(1.5 * Math.pow(1.5, t) * Math.cos(Math.PI * t / 3));
        assertTrue(tripped, "growing swings trip");

        GridCoupling.Runaway tiny = new GridCoupling.Runaway(0.5);
        for (int t = 0; t < 30; t++)                     // growing but still below the floor
            assertFalse(tiny.update(1e-6 * Math.pow(1.5, t) * Math.cos(Math.PI * t)));
    }

    @Test
    void startUpFromZeroIsNotAReversal() {
        GridCoupling.AcTracker t = new GridCoupling.AcTracker();
        t.update(new double[]{0, 0, 0, 1e-6});
        t.update(new double[]{50, 120, 244});
        assertFalse(t.isAc(1));
    }

    @Test
    void negativeResistanceTripsBeforeAnythingReachesASolver() {
        // rho used to home in on |R| and the next solve divided by rho + R = 0: 10^17 V in one tick.
        for (double r : new double[]{-0.3, -0.52, -1, -2, -5, -20, -200, -5000}) {
            Result res = run(true, 300, 2.6, 244, r, 400);
            assertTrue(res.runawayTick() >= 0, "must trip, R " + r);
            assertTrue(res.peakVolts() <= 300.0 * 1.01, "no overvoltage before the trip, R " + r + ": " + res.peakVolts());
            assertTrue(res.peakAmps() < 1.0, "no current to speak of before the trip, R " + r + ": " + res.peakAmps());
        }
    }

    @Test
    void openReceiverSettlesOnTheSourceVoltage() {
        // rho was capped at 10 kOhm and needed 1 uA to read: the diode then held twice the source on the far side.
        for (double load : new double[]{1e5, 1e6, 1e9}) {
            Result r = run(true, 120, 0.3, 0, load, 400);
            assertEquals(120.0, r.vReceiver(), 0.01, "load " + load);
            assertEquals(-1, r.runawayTick(), "load " + load);
        }
    }

    @Test
    void loadSwitchedOffSettlesOnTheSourceVoltage() {
        for (double after : new double[]{100, 1000, 1e5, 1e9}) {
            int[] high = {0};
            double[] last = {0};
            for (int end = 301; end <= 340; end++) {
                Sides s = new Sides(120, 0.3, 0, 20);
                Result r = run(true, s, end, (t, sides) -> sides.ceeR = t >= 300 ? after : 20);
                if (r.vReceiver() > 1.5 * 120)
                    high[0]++;
                last[0] = r.vReceiver();
                assertEquals(-1, r.runawayTick(), "no trip, load " + after);
            }
            assertTrue(high[0] <= 2, "at most the two lag ticks above the source, load " + after + ": " + high[0]);
            assertEquals(120 * after / (after + 0.3), last[0], 0.05, "settles, load " + after);
        }
    }

    @Test
    void passiveChangesNeverTrip() {
        // a motor stepping its load every 13 ticks, a lamp switched on and off, the source switched, a battery charging up
        assertEquals(-1, run(true, new Sides(240, 0.3, 0, 20), 1200,
                (t, s) -> s.ceeR = (t / 13) % 2 == 0 ? 10 : 20).runawayTick(), "motor");
        assertEquals(-1, run(true, new Sides(120, 0.3, 0, 20), 1200,
                (t, s) -> s.ceeR = (t / 60) % 2 == 0 ? 20 : 1e9).runawayTick(), "switched lamp");
        assertEquals(-1, run(true, new Sides(120, 0.3, 0, 20), 1200,
                (t, s) -> s.pgE = (t / 80) % 2 == 0 ? 120 : 0).runawayTick(), "switched source");
        assertEquals(-1, run(true, new Sides(300, 2.6, 230, 1.1), 1200,
                (t, s) -> s.ceeE = 230 + t * 0.01).runawayTick(), "charging battery");
        assertEquals(-1, run(false, new Sides(0, 20, 244, 1.1), 1200,
                (t, s) -> s.pgR = (t / 13) % 2 == 0 ? 10 : 20).runawayTick(), "motor on PG");
    }

    @Test
    void runawayCatchesARunOffOnlyOnceSettled() {
        GridCoupling.Runaway soft = new GridCoupling.Runaway(0.5);
        for (int t = 0; t < 40; t++)
            assertFalse(soft.update(Math.pow(1.5, t), false), "soft start");
        GridCoupling.Runaway runOff = new GridCoupling.Runaway(0.5);
        boolean tripped = false;
        for (int t = 0; t < 30 && !tripped; t++)
            tripped = runOff.update(Math.pow(1.5, t), true);
        assertTrue(tripped, "a run-off after settling trips");
        GridCoupling.Runaway ramp = new GridCoupling.Runaway(0.5);
        for (int t = 0; t < 400; t++)
            assertFalse(ramp.update(3.0 * t, true), "a steady ramp (dusk) is no run-off");
    }

    @Test
    void physicalRejectsWhatNoBlockCanMake() {
        double[] ok = {230}, okI = {5};
        assertTrue(GridCoupling.physical(230, 5, ok, okI));
        assertFalse(GridCoupling.physical(Double.NaN, 5, ok, okI));
        assertFalse(GridCoupling.physical(230, 5, new double[]{2.02e9}, okI));
        assertFalse(GridCoupling.physical(230, 2.1e7, ok, okI));
        assertFalse(GridCoupling.physical(new GridCoupling.Drive(Double.POSITIVE_INFINITY, 1, 0, 1, GridCoupling.Path.WAVE)));
        assertTrue(GridCoupling.physical(GridCoupling.OPEN));
    }

    @Test
    void goggleNumbersDoNotSaturate() {
        assertEquals("2022.81", GridCoupling.twoDecimals(2022.8125f));
        assertEquals("2022812140", GridCoupling.twoDecimals(2.02281214e9));
        assertEquals("?", GridCoupling.twoDecimals(Double.NaN));
    }

    // --- several couplers between one PG bus and one CEE bus ---------------------------------------

    private static final class Coupler {
        final boolean forward;
        final GridCoupling engine = new GridCoupling();
        GridCoupling.Drive drive = GridCoupling.OPEN;
        GridCoupling.Step last;
        GridCoupling.CeeSide cee = new GridCoupling.CeeSide(new double[]{0}, new double[]{0}, 0, GridCoupling.SENSE);
        double iPg, iCee;

        Coupler(boolean forward) {
            this.forward = forward;
        }

        boolean diodeClosed() {
            return last != null && (last.forwardDiode() || last.reverseDiode());
        }
    }

    /** PG bus with every coupler's diode solved exactly (the consistent conduct set). */
    private static void solvePgBus(double e, double r, Coupler[] cs) {
        for (int mask = (1 << cs.length) - 1; mask >= 0; mask--) {
            double g = 1 / r, s = e / r;
            for (int k = 0; k < cs.length; k++)
                if (!cs[k].diodeClosed() || (mask >> k & 1) == 1) {
                    g += 1 / cs[k].drive.pgResistance();
                    s += cs[k].drive.pgEmf() / cs[k].drive.pgResistance();
                }
            double v = s / g;
            boolean consistent = true;
            for (int k = 0; k < cs.length; k++) {
                Coupler c = cs[k];
                double i = (v - c.drive.pgEmf()) / c.drive.pgResistance();
                boolean on = !c.diodeClosed() || (mask >> k & 1) == 1;
                if (c.diodeClosed() && on != (c.last.forwardDiode() ? i > -1e-12 : i < 1e-12))
                    consistent = false;
                c.iPg = on ? i : 0;
            }
            if (consistent)
                return;
        }
        throw new IllegalStateException("no consistent diode state");
    }

    /** Runs the couplers; returns the CEE bus voltage at the end, or NaN if any coupler tripped. */
    private static double runBus(double pgE, double pgR, double ceeE, double ceeR, Coupler[] cs, int ticks, Script script) {
        Sides sides = new Sides(pgE, pgR, ceeE, ceeR);
        double vCee = 0;
        for (int t = 0; t < ticks; t++) {
            if (script != null)
                script.at(t, sides);
            double g = 1 / sides.ceeR, s = sides.ceeE / sides.ceeR;
            for (Coupler c : cs) {
                g += 1 / c.drive.ceeResistance();
                s += c.drive.ceeEmf() / c.drive.ceeResistance();
            }
            vCee = s / g;
            double[] emf = new double[cs.length], res = new double[cs.length];
            for (int k = 0; k < cs.length; k++) {
                emf[k] = cs[k].drive.ceeEmf();
                res[k] = cs[k].drive.ceeResistance();
                cs[k].iCee = (emf[k] - vCee) / res[k];
            }
            solvePgBus(sides.pgE, sides.pgR, cs);
            for (int k = 0; k < cs.length; k++) {
                Coupler c = cs[k];
                double vPg = c.drive.pgEmf() + c.drive.pgResistance() * c.iPg;
                c.last = c.engine.tick(c.forward ? GridCoupling.Direction.PG_TO_CEE : GridCoupling.Direction.CEE_TO_PG,
                        new GridCoupling.PgSide(vPg, c.iPg, c.drive.pgEmf(), c.drive.pgResistance()), c.cee);
                if (c.last.trip() != GridCoupling.Trip.NONE)
                    return Double.NaN;
                c.drive = c.last.drive();
                c.cee = new GridCoupling.CeeSide(new double[]{vCee}, new double[]{c.iCee}, emf[k], res[k]);
            }
        }
        return vCee;
    }

    @Test
    void parallelCouplersShareTheLoad() {
        for (int n = 2; n <= 3; n++) {
            Coupler[] cs = new Coupler[n];
            for (int k = 0; k < n; k++)
                cs[k] = new Coupler(true);
            double v = runBus(120, 0.3, 0, 20, cs, 800, null);
            assertEquals(120 * 20 / 20.3, v, 1e-3, n + " couplers");
            for (Coupler c : cs)
                assertEquals(120 / 20.3 / n, c.iCee, 1e-3, "equal share, " + n + " couplers");
        }
    }

    @Test
    void twoWayPairNeverTrips() {
        // A CPG -> CEE and a CEE -> CPG coupler on the same two nets: a two-way connection. The idle one
        // must not read the other's soft start as its own run-off.
        Coupler[] lamp = {new Coupler(true), new Coupler(false)};
        assertEquals(120 * 20 / 20.3, runBus(120, 0.3, 0, 20, lamp, 800, null), 1e-3, "PG feeds a CEE lamp");
        Coupler[] battery = {new Coupler(true), new Coupler(false)};
        assertFalse(Double.isNaN(runBus(120, 0.3, 244, 1.1, battery, 800, null)), "a CEE battery above PG feeds back");
    }

    @Test
    void parallelCouplersIntoAnEmptyNetReleaseWhenALoadAppears() {
        // Known limit: with nothing but couplers on the CEE net the blocked diodes hold up to twice the
        // source there (each reflects the other). The first real load releases it, with no overvoltage.
        Coupler[] cs = {new Coupler(true), new Coupler(true)};
        double v = runBus(120, 0.3, 0, 1e12, cs, 800, (t, s) -> {
            if (t >= 400)
                s.ceeR = 20;
        });
        assertEquals(120 * 20 / 20.3, v, 1e-3);
    }
}
