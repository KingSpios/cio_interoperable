package com.cio.createinteroperable.inverter.cee;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pure protection pieces: thermal image, supply relay and the current-limit clamps. */
class ConverterProtectionTest {


    @Test
    void relayDropsAtOnceAndPicksUpAfterASecond() {
        ConverterProtection.Relay relay = new ConverterProtection.Relay();
        int ticks = 0;
        while (!relay.update(true, true)) {
            ticks++;
        }
        assertEquals(ConverterProtection.RESTART_TICKS - 1, ticks);
        assertFalse(relay.update(false, false), "out of band: drops at once");
        // Hovering at the edge: inside the run band, outside the pick-up band: stays off.
        for (int t = 0; t < 200; t++) {
            assertFalse(relay.update(t % 2 == 0, false));
        }
    }

    @Test
    void rectifierClampHoldsTheCurrentOnAnyLoad() {
        double r = RectifierCore.R_ON, limit = 7.5;
        // Closed loop: a 540 V six-pulse envelope into a battery (400 V behind 0.5 ohm) and into a
        // resistor, the gain learnt on the fly as RectifierCore does. Settles on the limit, no spike.
        for (double[] load : new double[][]{{400, 0.5}, {0, 20}, {0, 0.01}}) {
            double vb = load[0], rb = load[1];
            double gain = 0, e = vb, v = vb, ePrev = Double.NaN, vPrev = Double.NaN, worst = 0, last = 0;
            for (int k = 0; k < 2000; k++) {
                double natural = 540 + 20 * Math.cos(k * 2 * Math.PI / 5.3);
                e = Rectifying.dcEmf(natural, v, e, r, gain, limit);
                double i = Math.max(0, (e - vb) / (r + rb));
                v = vb + rb * i;
                if (Double.isFinite(ePrev)) {
                    gain = Rectifying.learnGain(gain, v - vPrev, e - ePrev);
                }
                ePrev = e;
                vPrev = v;
                if (k > 200) {
                    worst = Math.max(worst, i);
                }
                last = i;
            }
            double natural = Math.min(540 - 20, 540) ;
            double expected = Math.min(limit, (natural - vb) / (r + rb));
            assertTrue(worst <= limit * 1.02, "never past the limit: " + worst + " A on " + vb + " V / " + rb + " ohm");
            assertTrue(last >= 0.9 * Math.min(limit, expected), "and it gives what it may: " + last + " A on " + rb + " ohm");
        }
        assertEquals(0.91, Rectifying.learnGain(0, 0.91, 1.0), 1e-12, "a battery behind 0.5 ohm through 0.05");
        assertEquals(0.3, Rectifying.learnGain(0.3, 5, 0.001), 1e-12, "no EMF step: keeps what it knew");
        assertEquals(1.0, Rectifying.learnGain(0, 2, 1), 1e-12, "never above an open load");
        assertEquals(0, Rectifying.dcEmf(Double.NaN, 0, 0, r, 0, limit));
        assertEquals(500, Rectifying.dcEmf(500, Double.NaN, 0, r, 0, limit), 1e-9);
        assertEquals(0, Rectifying.dcEmf(500, -1000, -1000, r, 0, limit), 1e-9, "never negative");
    }

    @Test
    void inverterClampHoldsTheInductorCurrent() {
        double r = InverterCore.R_ON, ld = 3.2, limit = 10;
        // A short (gain 0): the predicted current is exactly at the limit.
        double e = Inverting.limitEmf(500, 0, 0, 0, r, ld, 0, limit);
        assertEquals(limit, (e + ld * 0 - 0) / (r + ld), 1e-9);
        // Open (gain ~1): free to follow the reference.
        assertEquals(300, Inverting.limitEmf(300, 290, 290, 0, r, ld, 1.0, limit), 1e-9);
        assertEquals(0, Inverting.limitEmf(Double.NaN, 0, 0, 0, r, ld, 0, limit));
    }

    @org.junit.jupiter.api.Test
    void thereIsNoCurrentLimit() {
        ConverterProtection.Thermal thermal = new ConverterProtection.Thermal();
        for (int i = 0; i < 5000; i++) {
            thermal.update(3.0);
        }
        org.junit.jupiter.api.Assertions.assertEquals(ConverterProtection.UNLIMITED, thermal.limitPu());
        org.junit.jupiter.api.Assertions.assertFalse(thermal.foldedBack());
    }
}
