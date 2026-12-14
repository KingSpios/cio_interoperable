package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The inverter joining a grid: the whole {@link InverterCore} (current-controlled bridge, DC port
 * on a battery) and its {@link GridTie} on CEE's own solver, on both source conventions.
 *
 * <p>The grid: a three-phase source (230 V per phase, 50 Hz) behind 1 ohm per line, a 10 ohm per
 * phase star load on the bus, so the bus sags to about 208 V. The inverter's phases go to the bus.
 * It must listen, sync, then feed real power in phase (raising the bus, with the grid's own source
 * delivering less), and stop within a second or two of the grid going.</p>
 */
class InverterGridTieSolveTest {
    private static final double GRID_RMS = 230.0;
    private static final double HZ = 50.0;
    private static final double LINE_OHMS = 1.0;
    private static final double LOAD_OHMS = 10.0;
    private static final double DC = 1000.0;

    /** A source like CEE's alternator winding: Norton with R = max(v^2 / (4 P / 3), 0.01), sagging at its peaks. */
    static final class SoftWinding extends MicroTickingElectricalProperties {
        double startAngle, step, peak, power;

        @Override
        public void tick(double[] all, int microTick, int total, int n1, int n2) {
            double v = peak * Math.sin(Math.toRadians(startAngle + step * microTick));
            resistance = Math.max(v * v / (4 * power / 3), 0.01);
            currentSource = v / resistance;
        }
    }

    private final boolean saved = CeeSignConvention.n1Positive;
    private final InverterCore inverter = SolveHarness.primed(new InverterCore(InverterDevice.CEE_STYLE_MAX_POWER, 42));
    private final InverterCore spare = new InverterCore(20000, 7);
    private final SoftWinding[] soft = {new SoftWinding(), new SoftWinding(), new SoftWinding()};
    private double gridAngle;
    private double busRms;
    /** Mean power the grid's own source delivers this tick, watts. */
    private double gridSourceWatts;

    private enum Source { STIFF, SOFT, NONE }

    @AfterEach
    void restore() {
        CeeSignConvention.n1Positive = saved;
    }

    private void tick(boolean dev, Source source, boolean acb) {
        SolveHarness h = new SolveHarness(dev);
        inverter.begin(SolveHarness.MICRO_TICKS);
        InWorldNode[] inv = SolveHarness.wireInverter(h, inverter, 0, DC, 0.01);
        InWorldNode loadStar = SolveHarness.node(9, 20);
        InWorldNode[] gen = null;
        if (source == Source.STIFF) {
            gen = SolveHarness.wireSineGrid(h, spare.legs, 10, GRID_RMS, HZ, gridAngle, acb);
        } else if (source == Source.SOFT) {
            InWorldNode star = SolveHarness.node(9, 10);
            gen = new InWorldNode[4];
            double[] off = InverterCore.offsets(acb);
            for (int i = 0; i < 3; i++) {
                gen[i] = SolveHarness.node(i, 10);
                soft[i].startAngle = gridAngle + off[i];
                soft[i].step = 360.0 * HZ / 20.0 / SolveHarness.MICRO_TICKS;
                soft[i].peak = Math.sqrt(2) * GRID_RMS;
                soft[i].power = 30000;
                h.forward(gen[i], star, soft[i]);
            }
            gen[3] = star;
            h.builder.defaultZeroPotential(star, 150);
        }
        for (int i = 0; i < 3; i++) {
            if (gen != null) {
                h.resistor(gen[i], inv[i], LINE_OHMS);
            }
            h.resistor(inv[i], loadStar, LOAD_OHMS);
        }
        double[] all = h.solve();
        inverter.finish();
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double v = SolveHarness.rms(all, h.index(inv[i]), h.index(loadStar));
            sum += v * v;
        }
        busRms = Math.sqrt(sum / 3);
        gridSourceWatts = 0;
        if (source == Source.STIFF) {
            for (InverterCore.Leg leg : spare.legs) {
                gridSourceWatts += leg.samples == 0 ? 0 : leg.sumVI / leg.samples;
            }
        }
        gridAngle = (gridAngle + 360.0 * HZ / 20.0) % 360.0;
    }

    private double powerFactor() {
        double p = 0, s = 0;
        for (int i = 0; i < 3; i++) {
            p += inverter.phaseWatts[i];
            s += inverter.phaseVolts[i] * inverter.phaseAmps[i];
        }
        return s == 0 ? 0 : p / s;
    }

    private void joinsAndFeeds(boolean dev, Source source, boolean acb) {
        inverter.enabled = true;
        inverter.setpoint = 230;
        int synced = -1;
        for (int t = 0; t < 60 && synced < 0; t++) {
            tick(dev, source, acb);
            if (inverter.grid.mode() == GridTie.Mode.FOLLOW) {
                synced = t;
            }
        }
        double sagged = busRms, gridAlone = gridSourceWatts;
        System.out.printf("dev=%s %s %s: synced after %d ticks, grid %.1f V %.2f Hz %s, its source gives %.0f W%n", dev, source,
                acb ? "ACB" : "ABC", synced, inverter.grid.reading().rms(), inverter.grid.reading().hz(),
                inverter.grid.reading().reversed() ? "ACB" : "ABC", gridAlone);
        assertTrue(synced >= GridTie.SYNC_TICKS - 1, "follows the grid after listening");
        assertEquals(HZ, inverter.grid.reading().hz(), 0.5, "grid frequency");
        assertEquals(acb, inverter.grid.reading().reversed(), "grid sequence");

        for (int t = 0; t < 120; t++) {
            tick(dev, source, acb);
        }
        System.out.printf("  bus %.1f V -> %.1f V, inverter %.0f W at PF %.3f (%.2f A of %.2f A rated), DC in %.0f W, grid source %.0f W, note %s%n",
                sagged, busRms, inverter.acWatts, powerFactor(), inverter.phaseAmps[0], inverter.ratedAmps,
                inverter.dcVolts() * inverter.dcAmps, gridSourceWatts, inverter.grid.note());
        assertEquals(GridTie.Mode.FOLLOW, inverter.grid.mode(), "still following");
        assertTrue(inverter.acWatts > 1000, "feeds real power into the grid");
        assertTrue(powerFactor() > 0.95, "its current is in phase with the grid's voltage");
        assertTrue(busRms > sagged + 2, "raises the sagging bus");
        assertTrue(inverter.dcVolts() * inverter.dcAmps > inverter.acWatts, "and the power comes from its DC side");
        assertTrue(inverter.phaseAmps[0] <= inverter.ratedAmps * 1.05, "never beyond its rated current");
        if (source == Source.STIFF) {
            assertTrue(gridSourceWatts < gridAlone - 1000, "the grid's own source delivers less: the inverter reduces its load");
        }

        int lostAfter = -1;
        for (int t = 0; t < 80 && lostAfter < 0; t++) {
            tick(dev, Source.NONE, acb);
            if (inverter.grid.mode() != GridTie.Mode.FOLLOW) {
                lostAfter = t;
            }
        }
        System.out.printf("  grid removed: stopped after %d ticks, note %s%n", lostAfter, inverter.grid.note());
        assertTrue(lostAfter >= 0 && lostAfter < 60, "notices the grid is gone (anti-islanding)");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void followsAStiffAbcGrid(boolean dev) {
        joinsAndFeeds(dev, Source.STIFF, false);
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void followsAStiffAcbGrid(boolean dev) {
        joinsAndFeeds(dev, Source.STIFF, true);
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void followsAnAlternatorLikeSoftSource(boolean dev) {
        joinsAndFeeds(dev, Source.SOFT, false);
    }

    @Test
    void standsByWhenTheGridIsAlreadyAtTarget() {
        inverter.enabled = true;
        inverter.setpoint = 100;
        for (int t = 0; t < 120; t++) {
            tick(false, Source.STIFF, false);
        }
        System.out.printf("setpoint under the grid: %s, inverter %.0f W%n", inverter.grid.note(), inverter.acWatts);
        assertEquals(GridTie.Mode.FOLLOW, inverter.grid.mode());
        assertEquals(GridTie.Note.STANDBY, inverter.grid.note());
        assertTrue(Math.abs(inverter.acWatts) < 100, "feeds nothing while the grid is above its target");
    }

    @Test
    void refusesAGridItsDcCantDrive() {
        GridTie low = new GridTie(7);
        GridSense.Reading grid = new GridSense.Reading(230, 50, false, 0, 360.0 * 50 / 20 / 32, true);
        for (int t = 0; t < 40; t++) {
            low.update(grid, 32, 600, 0, 20000, 100, false, false, 0, 0);
        }
        assertNotEquals(GridTie.Mode.FOLLOW, low.mode());
        assertNotEquals(GridTie.Mode.FORM, low.mode(), "never starts its own grid on top of another");
        assertEquals(GridTie.Note.DC_TOO_LOW, low.note());
        assertEquals(GridTie.neededDc(230), low.noteB(), 0.01, "says the DC it needs: 2 sqrt 2 x the phase volts");
        assertTrue(low.note().isFault());
    }

    @Test
    void formsItsOwnGridWhenNothingIsThere() {
        GridTie alone = new GridTie(3);
        for (int t = 0; t < GridTie.LISTEN_MIN_TICKS + GridTie.LISTEN_SPREAD_TICKS + 1; t++) {
            alone.update(GridSense.Reading.NONE, 32, DC, 0, 20000, 100, false, false, 0, 0);
        }
        assertEquals(GridTie.Mode.FORM, alone.mode());
        assertFalse(alone.note().isFault());
    }

    @Test
    void stopsFormingWhenAnotherSourceFightsIt() {
        GridTie formed = new GridTie(5);
        for (int t = 0; t < 60; t++) {
            formed.update(GridSense.Reading.NONE, 32, DC, 0, 20000, 100, false, false, 0, 0);
        }
        assertEquals(GridTie.Mode.FORM, formed.mode());
        for (int t = 0; t < GridTie.FOREIGN_TICKS; t++) {
            formed.update(GridSense.Reading.NONE, 32, DC, 0, 20000, 100, false, true, -2000, -1000);
        }
        assertEquals(GridTie.Mode.LISTEN, formed.mode());
        assertEquals(GridTie.Note.FOREIGN, formed.note());
    }

    @Test
    void overrideFormsAtOnceAndListensAgainWhenOff() {
        GridTie manual = new GridTie(9);
        GridSense.Reading grid = new GridSense.Reading(230, 50, false, 0, 360.0 * 50 / 20 / 32, true);
        manual.update(grid, 32, DC, 0, 20000, 100, true, false, 0, 0);
        assertEquals(GridTie.Mode.FORM, manual.mode(), "override forms at once");
        assertEquals(GridTie.Note.OVERRIDE, manual.note());
        manual.update(grid, 32, DC, 0, 20000, 100, false, false, 0, 0);
        assertEquals(GridTie.Mode.LISTEN, manual.mode(), "switched off: listens for a grid again");
        for (int t = 0; t < GridTie.SYNC_TICKS + 1; t++) {
            manual.update(grid, 32, DC, 0, 20000, 100, false, false, 0, 0);
        }
        assertEquals(GridTie.Mode.FOLLOW, manual.mode(), "and follows the grid it finds");
    }
}
