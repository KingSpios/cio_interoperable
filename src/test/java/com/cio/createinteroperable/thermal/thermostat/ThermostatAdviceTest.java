package com.cio.createinteroperable.thermal.thermostat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.cio.createinteroperable.thermal.aircon.HeatPump;
import com.cio.createinteroperable.thermal.climate.RoomDemand;

/** The EFFICIENCY tab's verdicts and recommendations on a few worked zones. */
class ThermostatAdviceTest {
    /** A zone at 35 C outside, set to 20, needing {@code holdHU} (negative = cooling), with the given units and venters. */
    private static ThermostatMapPacket.Analysis zone(float holdHU, int venters, ThermostatMapPacket.Unit... units) {
        return new ThermostatMapPacket.Analysis(35f, 20f, 26f, 600, 6f, 6f, 1f, 1f, holdHU, 0f, venters, 0f, 1200,
                List.of(units));
    }

    /** A Domestic line (tier 2) of {@code motors} at its rated cooling, feeding only this zone. */
    private static ThermostatMapPacket.Unit domestic(int motors) {
        float cool = (float) (motors * HeatPump.coolCapacityPerMotor(2, 35));
        return new ThermostatMapPacket.Unit(2, motors, 2, cool, 0f, 0f, motors * 6150f, 1f);
    }

    @Test
    void plentyOfPowerIsEasyAndSaysHowLong() {
        ThermostatAdvice.Advice advice = ThermostatAdvice.advise(zone(-90f, 8, domestic(2)));
        assertEquals(ThermostatAdvice.Verdict.EASY, advice.verdict());
        assertTrue(advice.cooling());
        assertTrue(advice.seconds() > 0, "it is 6 C warm: it takes a while");
        assertTrue(advice.secondsTurbo() < advice.seconds(), "TURBO gets there sooner");
        assertTrue(!advice.recommends(), "nothing to add");
    }

    @Test
    void tooLittleCoolingIsShortAndAsksForMotors() {
        ThermostatAdvice.Advice advice = ThermostatAdvice.advise(zone(-300f, 8, domestic(1)));
        assertEquals(ThermostatAdvice.Verdict.SHORT, advice.verdict());
        assertTrue(advice.settleC() > 20, "it settles warm");
        // Running at 80 %: 300 / 0.8 = 375 HU/t of units, one Domestic motor gives ~160: 2 more (rounded up) or more.
        double perMotor = HeatPump.coolCapacityPerMotor(2, 35);
        assertEquals((int) Math.ceil((375 - perMotor) / perMotor), advice.addMotors());
        assertEquals(0, advice.addVenters(), "8 venters carry 400 HU/t: enough");
    }

    @Test
    void tooFewVentersIsCalledOut() {
        ThermostatAdvice.Advice advice = ThermostatAdvice.advise(zone(-200f, 2, domestic(4)));
        assertEquals(ThermostatAdvice.Verdict.SHORT, advice.verdict(), "2 venters carry only 100 HU/t");
        assertEquals(0, advice.addMotors(), "the units are big enough");
        assertEquals(3, advice.addVenters(), "250 HU/t of air needs 5 venters: 3 more");
    }

    @Test
    void nothingServingTheZoneSaysWhatToAdd() {
        ThermostatAdvice.Advice advice = ThermostatAdvice.advise(zone(-50f, 0));
        assertEquals(ThermostatAdvice.Verdict.NOTHING, advice.verdict());
        assertTrue(advice.addMotors() > 0 && advice.addVenters() > 0);
    }

    @Test
    void aZoneThatHoldsItselfIsIdle() {
        assertEquals(ThermostatAdvice.Verdict.IDLE, ThermostatAdvice.advise(zone(-0.4f, 4, domestic(1))).verdict());
    }

    /** etaTicks: full output while the push (gain x error x load) is over the margin, then the gain's exponential tail. */
    @Test
    void etaFollowsTheMeteringLaw() {
        for (boolean turbo : new boolean[]{true, false}) {
            double g = RoomDemand.gain(1000, turbo, RoomDemand.ACTUATOR_LAG_TICKS);
            double es = 5 / g;
            double expected = 1000 * Math.log(15 / (es + 5)) + 1000 / (1 + g) * Math.log(es / 0.25);
            assertEquals(expected, ThermostatAdvice.etaTicks(10, 5, 1000, turbo), 1e-6);
        }
        assertEquals(0, ThermostatAdvice.etaTicks(0.2, 5, 1000, false), 1e-9);
    }

    /** The estimate against a room run by the same law (no lags): within a few percent, TURBO and not. */
    @Test
    void etaMatchesASimulatedRoom() {
        double load = 20, tau = 4000, outside = 0, target = 21, deliver = 600;
        double hold = load * (target - outside);
        for (boolean turbo : new boolean[]{false, true}) {
            double g = RoomDemand.gain(tau, turbo, RoomDemand.ACTUATOR_LAG_TICKS);
            double t = 5, ticks = 0;
            while (target - t > ThermostatAdvice.THERE_C && ticks < 200_000) {
                double u = Math.min(deliver, hold + g * (target - t) * load);
                t += (outside + u / load - t) / tau;
                ticks++;
            }
            double predicted = ThermostatAdvice.etaTicks(target - 5, (deliver - hold) / load, tau, turbo);
            assertEquals(1.0, ticks / predicted, 0.03, (turbo ? "TURBO" : "normal") + ": simulated " + ticks + " vs " + predicted);
        }
    }
}
