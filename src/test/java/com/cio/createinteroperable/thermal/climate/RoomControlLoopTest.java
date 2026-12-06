package com.cio.createinteroperable.thermal.climate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.cio.createinteroperable.thermal.thermostat.ThermostatAdvice;

/**
 * The room controller ({@link RoomDemand#law}) closed around the climate model's own room, with what the real game
 * adds on top: the thermostat reads a stratified spot (7.5 % past the room's mean offset), the air reaches the room
 * through the damper, the venter's flow and the unit's compressor ramp (each a lag), the venters carry at most so much,
 * the controller steps once a second, and part of the air never arrives (the model doesn't know). The units only cool
 * (or only heat): once past the setting they can't undo it, so the room must land on it.
 * <p>
 * The case the player reported: 2,000 blocks (time constant 4,000 ticks, 20 HU/t per degree), 28 C outside, set to
 * 15 C: TURBO went past and settled at 13.3, normal stopped at 17.5, and turning TURBO off shot it to 18.
 */
class RoomControlLoopTest {
    private static final double STRAT = 1.075, REACH = 600;

    /** One room and its air, stepped tick by tick. */
    private static final class Room {
        final double tau, load, outside, set, arrives;
        final boolean heat;
        double mean, damper, flow, unit, trim, need, prevHeading = Double.NaN;
        long tick;
        /** Furthest past the setting the reading went (positive = past), the latest reading, ticks to within 0.25 C. */
        double past = -Double.MAX_VALUE, reached = -1;

        Room(double blocks, double outside, double set, double arrives) {
            this.tau = 2 * blocks;
            this.load = blocks / 100;
            this.outside = outside;
            this.set = set;
            this.arrives = arrives;
            this.heat = set > outside;
            this.mean = outside;
        }

        double reading() {
            return outside + STRAT * (mean - outside);
        }

        Room run(int ticks, boolean turbo) {
            double gain = RoomDemand.gain(tau, turbo, RoomDemand.ACTUATOR_LAG_TICKS);
            for (int i = 0; i < ticks; i++, tick++) {
                if (tick % RoomDemand.TRIM_STEP_TICKS == 0) {
                    double heading = outside + unit * arrives / load;
                    double[] law = RoomDemand.law(set, reading(), outside, STRAT, load, 0, tau, gain, heading, prevHeading,
                            trim, REACH, tick == 0 ? 0 : RoomDemand.TRIM_STEP_TICKS);
                    trim = law[2];
                    need = law[3];
                    prevHeading = law[4];
                }
                double call = heat ? Math.max(0, Math.min(REACH, need)) : Math.max(-REACH, Math.min(0, need));
                damper += (call - damper) * 0.1;
                flow += (damper - flow) * 0.08;
                unit += (flow - unit) * 0.05;
                mean += (outside + unit * arrives / load - mean) / tau;
                double r = reading();
                past = Math.max(past, heat ? r - set : set - r);
                if (reached < 0 && Math.abs(r - set) <= ThermostatAdvice.THERE_C) {
                    reached = tick;
                }
            }
            return this;
        }
    }

    /** The player's room: 2,000 blocks, 28 C outside, set to 15 C, a tenth of the air lost on the way. */
    private static Room reported() {
        return new Room(2000, 28, 15, 0.9);
    }

    @Test
    void turboLandsOnTheSettingWithoutPassingIt() {
        Room room = reported().run(30_000, true);
        assertTrue(room.past < 0.05, "never past the setting: " + room.past);
        assertEquals(15, room.reading(), 0.05, "settles on the setting");
    }

    @Test
    void normalReachesTheSettingToo() {
        Room room = reported().run(40_000, false);
        assertTrue(room.past < 0.05, "never past the setting: " + room.past);
        assertEquals(15, room.reading(), 0.05, "settles on the setting, the missing air paid for");
    }

    @Test
    void turboIsFasterThanNormal() {
        double turbo = reported().run(40_000, true).reached;
        double normal = reported().run(40_000, false).reached;
        assertTrue(turbo > 0 && normal > 0, "both get there");
        assertTrue(turbo < normal, "TURBO " + turbo + " ticks, normal " + normal);
    }

    @Test
    void switchingTurboOffAtTheSettingKeepsIt() {
        Room room = reported().run(30_000, true);
        room.past = -Double.MAX_VALUE;
        double before = room.reading();
        room.run(20_000, false);
        assertTrue(room.past < 0.05, "not past the setting after switching: " + room.past);
        assertEquals(before, room.reading(), 0.1, "no jump");
        assertEquals(15, room.reading(), 0.05);
    }

    @Test
    void aBigLossIsStillPaidFor() {
        // 40 % of the air lost: the push alone would stop over 2 C short (the "17.5 C" the player saw).
        for (boolean turbo : new boolean[]{true, false}) {
            Room room = new Room(2000, 28, 15, 0.6).run(40_000, turbo);
            assertTrue(room.past < 0.05, "never past: " + room.past);
            assertEquals(15, room.reading(), 0.05, (turbo ? "TURBO" : "normal") + " settles on the setting");
        }
    }

    @Test
    void everyRoomSizeLandsWithoutPassing() {
        for (double blocks : new double[]{20, 50, 100, 200, 500, 1000, 2000, 4000}) {
            for (double arrives : new double[]{1.0, 0.8}) {
                if ((28 - 15) / STRAT * blocks / 100 / arrives > 0.9 * REACH) {
                    continue; // more than the devices give: it falls short, rightly (the EFFICIENCY tab says so)
                }
                for (boolean turbo : new boolean[]{true, false}) {
                    Room room = new Room(blocks, 28, 15, arrives).run(40_000, turbo);
                    String what = blocks + " blocks, " + arrives + " arrives, " + (turbo ? "TURBO" : "normal");
                    assertTrue(room.past < 0.05, what + ": past by " + room.past);
                    assertEquals(15, room.reading(), 0.06, what);
                }
            }
        }
    }

    @Test
    void heatingLandsToo() {
        for (boolean turbo : new boolean[]{true, false}) {
            Room room = new Room(2000, 0, 21, 0.9).run(40_000, turbo);
            assertTrue(room.past < 0.05, "never past: " + room.past);
            assertEquals(21, room.reading(), 0.05);
        }
    }

    @Test
    void theEstimateMatchesTheLoop() {
        // Nothing lost: full output would take the room this far past the setting, in the sensor's frame.
        for (boolean turbo : new boolean[]{true, false}) {
            Room room = new Room(2000, 28, 15, 1.0);
            double hold = (28 - 15) / STRAT * room.load;
            double margin = (REACH - hold) / room.load * STRAT;
            double simulated = room.run(40_000, turbo).reached;
            double predicted = ThermostatAdvice.etaTicks(28 - 15, margin, room.tau, turbo);
            assertEquals(1.0, simulated / predicted, 0.15, (turbo ? "TURBO" : "normal") + ": simulated " + simulated
                    + " vs estimated " + predicted);
        }
    }
}
