package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * {@link CeeSignConvention}: detection, and that a micro-ticker connected with
 * {@code first / second} reads {@code V(plus) - V(minus)} and measures the current that really
 * flows, on CEE 1.1 (native here) and 1.2 dev (emulated by {@link DevSolverStamp}). The truth comes
 * from the solved node voltages across a known load.
 */
class CeeSignConventionSolveTest {
    private final boolean saved = CeeSignConvention.n1Positive;

    @AfterEach
    void restore() {
        CeeSignConvention.n1Positive = saved;
    }

    @Test
    void markerIsAbsentFromTheCee11JarWeTestAgainst() {
        assertFalse(saved, "CEE 1.1.x has no NortonProperties, so the 1.1 convention is detected");
    }

    @ParameterizedTest(name = "dev solver = {0}")
    @ValueSource(booleans = {false, true})
    void aSourceReadsWhatTheLoadReallyTakes(boolean dev) {
        InverterCore spare = new InverterCore(20000, 1);
        SolveHarness h = new SolveHarness(dev);
        InWorldNode[] grid = SolveHarness.wireSineGrid(h, spare.legs, 0, 230, 50, 0, false);
        InWorldNode star = SolveHarness.node(9, 5);
        for (int i = 0; i < 3; i++) {
            h.resistor(grid[i], star, 20);
        }
        double[] all = h.solve();
        for (int i = 0; i < 3; i++) {
            InverterCore.Leg leg = spare.legs[i];
            double reads = Math.sqrt(leg.sumI2 / leg.samples), watts = leg.sumVI / leg.samples;
            double truth = SolveHarness.rms(all, h.index(grid[i]), h.index(star)) / 20;
            System.out.printf("dev=%s L%d: reads %.3f A / %.0f W, load takes %.3f A%n", dev, i + 1, reads, watts, truth);
            assertEquals(truth, reads, 0.01 * truth);
            assertEquals(truth * truth * 20, watts, 0.02 * truth * truth * 20, "power flows out of the source");
            // Forward connection: the terminal sample is V(phase) - V(star) on either convention.
            assertEquals(all[h.index(grid[i]) * SolveHarness.MICRO_TICKS + 5] - all[h.index(grid[3]) * SolveHarness.MICRO_TICKS + 5],
                    leg.terminal[5], 1e-6);
        }
    }
}
