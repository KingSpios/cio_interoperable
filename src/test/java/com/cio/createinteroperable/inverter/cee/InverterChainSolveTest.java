package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DC -> Inverter -> Rectifier -> DC load, both bridges at full output, on CEE's own solver: no
 * voltage and no power may come out of nowhere. A bridge's AC is at most 0.354 x its DC per phase;
 * a six-pulse rectifier gives 1.35 x the volts between phases; so the chain gives back about
 * {@code 1.35 x sqrt 3 x 0.354 = 0.83} of its DC, less the drops.
 */
class InverterChainSolveTest {
    private final boolean saved = CeeSignConvention.n1Positive;

    @AfterEach
    void restore() {
        CeeSignConvention.n1Positive = saved;
    }

    @Test
    void theChainLosesVoltageAndPowerAsRealBridgesDo() {
        InverterCore inverter = new InverterCore(InverterDevice.CEE_STYLE_MAX_POWER, 11);
        inverter.enabled = true;
        inverter.override = true;
        inverter.frequency = 50;
        SolveHarness.primed(inverter);
        RectifierCore rectifier = new RectifierCore(RectifierDevice.CEE_MAX_POWER);
        rectifier.enabled = true;
        double dcIn = 0, dcOut = 0;
        int measured = 0;
        for (int t = 0; t < 120; t++) {
            SolveHarness h = new SolveHarness(false);
            inverter.begin(SolveHarness.MICRO_TICKS);
            rectifier.begin(SolveHarness.MICRO_TICKS);
            InWorldNode[] inv = SolveHarness.wireInverter(h, inverter, 0, 2000, 0.01);
            InWorldNode[] rect = SolveHarness.wireRectifier(h, rectifier, 20);
            for (int i = 0; i < 3; i++) {
                h.resistor(inv[i], rect[i], 0.05);
            }
            h.load(rect[4], rect[5], 400);
            h.solve();
            inverter.finish();
            rectifier.finish(0, SolveHarness.MICRO_TICKS);
            if (t >= 80) {
                dcIn += inverter.dcVolts() * inverter.dcAmps;
                dcOut += rectifier.dcWatts;
                measured++;
            }
        }
        dcIn /= measured;
        dcOut /= measured;
        double ratio = rectifier.dcVolts / 2000;
        System.out.printf("2000 V DC -> %.0f V per phase -> %.0f V between phases -> %.0f V DC (x%.3f); %.0f W in, %.0f W out (%.1f %%)%n",
                inverter.phaseVolts[0], rectifier.lineAvg, rectifier.dcVolts, ratio, dcIn, dcOut, 100 * dcOut / dcIn);
        assertEquals(1.35 * Math.sqrt(3) * InverterCore.maxPhaseRms(1), ratio, 0.03, "about 0.83 of the DC comes back");
        assertTrue(dcOut < dcIn, "no power gained");
        assertTrue(dcOut > 0.95 * dcIn, "losses are only the real drops and resistances");
    }
}
