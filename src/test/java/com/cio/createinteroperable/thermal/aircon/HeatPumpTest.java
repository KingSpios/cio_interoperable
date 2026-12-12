package com.cio.createinteroperable.thermal.aircon;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The heat pump numbers the design was agreed on (2026-11-17, a Premium unit: eta 0.45): COP 3.3 at 10 C outside,
 * 2.7 at 0, 2.3 at -10, 2.0 at -20; output falling smoothly with no cut-off; about 5-6 kW per motor at most.
 */
class HeatPumpTest {
    private static final int PREMIUM = 3;

    @Test
    void heatingCopFollowsCarnot() {
        assertEquals(3.33, HeatPump.copHeating(PREMIUM, 10), 0.02);
        assertEquals(2.70, HeatPump.copHeating(PREMIUM, 0), 0.02);
        assertEquals(2.27, HeatPump.copHeating(PREMIUM, -10), 0.02);
        assertEquals(1.96, HeatPump.copHeating(PREMIUM, -20), 0.02);
        assertEquals(1.54, HeatPump.copHeating(PREMIUM, -40), 0.02);
    }

    @Test
    void heatingNeverCostsMoreThanAResistiveElement() {
        for (int tier = 0; tier <= 4; tier++) {
            for (int c = -60; c <= 40; c += 5) {
                assertTrue(HeatPump.copHeating(tier, c) >= 1.0);
            }
        }
    }

    @Test
    void heatingCapacityFallsSmoothlyWithoutACutOff() {
        double previous = Double.MAX_VALUE;
        for (int c = 10; c >= -60; c--) {
            double cap = HeatPump.heatCapacityPerMotor(PREMIUM, c);
            assertTrue(cap > 0, "still heats at " + c);
            assertTrue(cap <= previous + 1e-9, "never rises as it gets colder");
            previous = cap;
        }
        assertEquals(160.0, HeatPump.heatCapacityPerMotor(PREMIUM, 7), 1e-6);
        assertEquals(160.0, HeatPump.heatCapacityPerMotor(PREMIUM, 20), 1e-6);
        assertEquals(160 * Math.exp(-0.022 * 27), HeatPump.heatCapacityPerMotor(PREMIUM, -20), 1e-6);
    }

    @Test
    void higherTiersHoldUpBetterInTheCold() {
        assertTrue(HeatPump.heatCapacityPerMotor(4, -25) > HeatPump.heatCapacityPerMotor(1, -25));
        assertTrue(HeatPump.copHeating(4, -25) > HeatPump.copHeating(1, -25));
    }

    @Test
    void aMotorNeverDrawsMoreThanItsNameplate() {
        for (int tier = 0; tier <= 4; tier++) {
            for (int c = -60; c <= 60; c++) {
                double heat = HeatPump.heatCapacityPerMotor(tier, c) * HeatPump.wattsPerHU(HeatPump.copHeating(tier, c));
                double cool = HeatPump.coolCapacityPerMotor(tier, c) * HeatPump.wattsPerHU(HeatPump.copCooling(tier, c));
                assertTrue(heat <= HeatPump.NAMEPLATE_WATTS + 1e-6, "heating tier " + tier + " at " + c);
                assertTrue(cool <= HeatPump.NAMEPLATE_WATTS + 1e-6, "cooling tier " + tier + " at " + c);
            }
        }
    }

    @Test
    void coolingGetsDearerInAHeatwave() {
        assertTrue(HeatPump.copCooling(PREMIUM, 45) < HeatPump.copCooling(PREMIUM, 25));
        assertEquals(2.27, HeatPump.copCooling(PREMIUM, 45), 0.02);
    }

    @Test
    void noFrostAboveSixDegrees() {
        assertEquals(0.0, HeatPump.frostPerTick(7, 1, 1));
        assertTrue(HeatPump.frostPerTick(-2, 1, 1) > HeatPump.frostPerTick(-30, 1, 1));
        assertTrue(HeatPump.frostPerTick(-30, 1, 1) > 0);
    }
}
