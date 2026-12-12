package com.cio.createinteroperable.thermal.climate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The room controller with a loss its model can't see (cold air that never arrives, a draught). Proportional push
 * alone settles off the setting; with the learned correction ({@link RoomDemand#nextTrim}) the extra output pays for
 * the loss and the room reaches the setting, without a big overshoot. The room is the climate model's own first-order
 * one: it drifts toward {@code outside + heat / load} with time constant {@code tau}.
 */
class RoomDemandTrimTest {
    private static final double LOAD = 2.0, TAU = 400, OUTSIDE = 30, SET = 20, HIDDEN_GAIN = 5.0, REACH = 100;

    /** Runs the room for {@code ticks}; returns {final temperature, the furthest it went below the setting}. */
    private static double[] run(boolean learn, int ticks) {
        double t = OUTSIDE, trim = 0, lowest = Double.MAX_VALUE;
        double hold = (SET - OUTSIDE) * LOAD; // what the model thinks holds the setting (cooling, negative)
        for (int tick = 0; tick < ticks; tick++) {
            double error = SET - t;
            double push = RoomDemand.PUSH_GAIN * error * LOAD;
            if (learn && tick % RoomDemand.TRIM_STEP_TICKS == 0 && tick > 0) {
                double ti = Math.max(RoomDemand.TRIM_MIN_TICKS, RoomDemand.TRIM_TIME_FACTOR * TAU);
                trim = RoomDemand.nextTrim(trim, error, LOAD, ti, RoomDemand.TRIM_STEP_TICKS, hold + push, REACH);
            }
            double delivered = Math.max(-REACH, Math.min(REACH, hold + trim + push));
            // The model misses HIDDEN_GAIN HU/t of heat getting in.
            double target = OUTSIDE + (delivered + HIDDEN_GAIN) / LOAD;
            t += (target - t) / TAU;
            if (tick > 2000) {
                lowest = Math.min(lowest, t);
            }
        }
        return new double[]{t, lowest};
    }

    @Test
    void pushAloneSettlesShortOfTheSetting() {
        double t = run(false, 40_000)[0];
        assertEquals(SET + HIDDEN_GAIN / (LOAD * (1 + RoomDemand.PUSH_GAIN)), t, 0.01, "the old behaviour: a steady error");
        assertTrue(t - SET > 0.5, "more than half a degree warm");
    }

    @Test
    void theLearnedCorrectionReachesTheSetting() {
        double[] result = run(true, 40_000);
        assertEquals(SET, result[0], 0.02, "settles on the setting");
        assertTrue(SET - result[1] < 0.3, "without a big overshoot: lowest " + result[1]);
    }

    @Test
    void theCorrectionNeverWindsUpPastWhatTheDevicesGive() {
        // Asking far more than the devices can give: the correction stops growing.
        double trim = 0;
        for (int i = 0; i < 1000; i++) {
            trim = RoomDemand.nextTrim(trim, -10, LOAD, 200, 20, -150, REACH);
        }
        assertEquals(0.0, trim, 1e-9, "the plan already asks for everything: nothing learned");
        for (int i = 0; i < 1000; i++) {
            trim = RoomDemand.nextTrim(trim, -10, LOAD, 200, 20, 0, REACH);
        }
        assertTrue(trim >= -REACH - 1e-9, "and never past the devices' reach");
    }
}
