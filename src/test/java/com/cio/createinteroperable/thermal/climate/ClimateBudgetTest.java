package com.cio.createinteroperable.thermal.climate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The room heat budget at its default balance (no config loaded, so {@link ClimateBalance} falls back to its
 * defaults: 0.01 HU/t per block per C, 0.1 per leak face, 2 ticks of inertia per block), checked
 * against the worked examples the design was agreed on: a 6x10x6 (360 air block) house.
 */
class ClimateBudgetTest {
    private static ClimateRoom house(int airBlocks, int leaks, double naturalC) {
        ClimateRoom room = new ClimateRoom();
        // airBlocks() = cells - deviceBlocks; give it exactly the air we want with no device blocks.
        java.util.Set<net.minecraft.core.BlockPos> cells = new java.util.HashSet<>();
        for (int i = 0; i < airBlocks; i++) {
            cells.add(new net.minecraft.core.BlockPos(i, 0, 0));
        }
        room.cells = cells;
        room.holes = leaks > 0 ? java.util.List.of(new RoomScan.Hole(RoomScan.Facing.SIDE, leaks, RoomScan.Kind.SKY))
                : java.util.List.of();
        room.naturalC = naturalC;
        room.bounds = new net.minecraft.world.phys.AABB(0, 0, 0, airBlocks, 6, 1);
        room.settleLeaks();
        return room;
    }

    private static void report(ClimateRoom room, double hu) {
        ClimateRoom.Member member = new ClimateRoom.Member();
        member.hu = hu;
        room.members.put(new ClimateDevice() {
            @Override
            public java.util.List<net.minecraft.core.BlockPos> climateSeeds() {
                return java.util.List.of(net.minecraft.core.BlockPos.ZERO);
            }

            @Override
            public net.minecraft.core.BlockPos climateAnchor() {
                return net.minecraft.core.BlockPos.ZERO;
            }

            @Override
            public boolean isRemoved() {
                return false;
            }
        }, member);
    }

    @Test
    void sealedHouseLoadIsOneHundredthPerBlock() {
        assertEquals(3.6, house(360, 0, 40).loadPerC(), 1e-9);
    }

    @Test
    void holdingTwentyBelowFortyTakesSeventyTwoHu() {
        ClimateRoom room = house(360, 0, 40);
        assertEquals(-72.0, room.huToHold(20.0), 1e-9);
        report(room, -72.0);
        assertEquals(20.0, room.targetTemperatureC(), 1e-9);
    }

    @Test
    void heatingFromMinusTwentyTakesOneFortyFourMbOfSteam() {
        ClimateRoom room = house(360, 0, -20);
        assertEquals(144.0, room.huToHold(20.0), 1e-9);
        report(room, 144.0);
        assertEquals(20.0, room.targetTemperatureC(), 1e-9);
    }

    @Test
    void anOpenDoorCostsFourMoreHuAtTwentyDegrees() {
        assertEquals(4.0, (house(360, 2, 40).loadPerC() - house(360, 0, 40).loadPerC()) * 20.0, 1e-9);
    }

    @Test
    void heatingAndCoolingCancelInOneRoom() {
        ClimateRoom room = house(360, 0, 10);
        report(room, 50.0);
        report(room, -50.0);
        assertEquals(50.0, room.heatingHU(), 1e-9);
        assertEquals(50.0, room.coolingHU(), 1e-9);
        assertEquals(0.0, room.targetOffsetC(), 1e-9);
    }

    @Test
    void roomSettlesWithInertiaNotInstantly() {
        ClimateRoom room = house(360, 0, -20);
        report(room, 144.0);
        room.step(ClimateBalance.STEP_TICKS);
        // time constant 720 ticks: one 20-tick step covers 20/720 of the gap
        assertEquals(40.0 * 20.0 / 720.0, room.offsetC(), 1e-9);
        // after 5 time constants (3600 ticks) it is within 1 % of the target
        for (int i = 1; i < 180; i++) {
            room.step(ClimateBalance.STEP_TICKS);
        }
        assertEquals(40.0, room.offsetC(), 0.4);
        assertTrue(room.offsetC() < 40.0);
    }

    @Test
    void sameSteamWarmsASmallRoomMoreThanABigOne() {
        ClimateRoom small = house(100, 0, 0);
        ClimateRoom big = house(1000, 0, 0);
        report(small, 24.0);
        report(big, 24.0);
        assertEquals(24.0, small.targetOffsetC(), 1e-9);
        assertEquals(2.4, big.targetOffsetC(), 1e-9);
    }

    @Test
    void iceMeltsOnlyAboveFreezingAndFasterWhenWarmer() {
        assertEquals(Integer.MAX_VALUE, RoomMelt.requiredTicks(0.0));
        assertEquals(Integer.MAX_VALUE, RoomMelt.requiredTicks(-5.0));
        assertEquals(Integer.MAX_VALUE, RoomMelt.requiredTicks(Double.NaN));
        assertTrue(RoomMelt.requiredTicks(1.0) > RoomMelt.requiredTicks(15.0));
        assertEquals(20, RoomMelt.requiredTicks(25.0));
    }
    @Test
    void indoorHeatSourcesWarmTheRoomButNotTheOutsideReading() {
        ClimateRoom room = new ClimateRoom();
        room.naturalC = 10.0;
        room.indoorC = 5.0;
        room.offsetC = 2.0;
        assertEquals(10.0, room.naturalC(), 1e-9);
        assertEquals(15.0, room.baselineC(), 1e-9);
        assertEquals(17.0, room.temperatureC(), 1e-9);
    }

    private static ClimateRoom withHole(RoomScan.Facing facing, int area, RoomScan.Kind kind) {
        ClimateRoom room = house(360, 0, 20);
        room.holes = java.util.List.of(new RoomScan.Hole(facing, area, kind));
        room.settleLeaks();
        return room;
    }

    @Test
    void heatEscapesUpAndColdEscapesDown() {
        double air = 3.6;
        ClimateRoom roof = withHole(RoomScan.Facing.UP, 4, RoomScan.Kind.SKY);
        assertEquals(air + 4 * 0.1 * 3.0, roof.loadPerC(true), 1e-9);
        assertEquals(air + 4 * 0.1 / 3.0, roof.loadPerC(false), 1e-9);
        ClimateRoom floor = withHole(RoomScan.Facing.DOWN, 4, RoomScan.Kind.HUGE);
        // into a huge space: major whatever its size
        assertEquals(air + 4 * 0.1 * 3.0 * 4.0, floor.loadPerC(false), 1e-9);
        assertEquals(air + 4 * 0.1 / 3.0 * 4.0, floor.loadPerC(true), 1e-9);
    }

    @Test
    void aThreeByThreeHoleIsMajor() {
        assertTrue(new RoomScan.Hole(RoomScan.Facing.SIDE, 9, RoomScan.Kind.SKY).major());
        assertTrue(!new RoomScan.Hole(RoomScan.Facing.SIDE, 8, RoomScan.Kind.SKY).major());
        assertTrue(new RoomScan.Hole(RoomScan.Facing.SIDE, 1, RoomScan.Kind.HUGE).major());
        assertEquals(3.6 + 9 * 0.1 * 4.0, withHole(RoomScan.Facing.SIDE, 9, RoomScan.Kind.SKY).loadPerC(true), 1e-9);
    }

    @Test
    void aNewLeakDrainsInGradually() {
        ClimateRoom room = house(360, 0, 20);
        room.holes = java.util.List.of(new RoomScan.Hole(RoomScan.Facing.SIDE, 10, RoomScan.Kind.SKY));
        room.step(ClimateBalance.STEP_TICKS);
        double full = 3.6 + 10 * 0.1 * 4.0;
        // A grace period first: the room has not lost anything yet, and reports it is recalculating.
        assertEquals(3.6, room.loadPerC(true), 1e-9);
        assertTrue(room.settling());
        for (int i = 0; i < ClimateBalance.LEAK_GRACE_TICKS / ClimateBalance.STEP_TICKS + 1; i++) {
            room.step(ClimateBalance.STEP_TICKS);
        }
        assertTrue(room.loadPerC(true) > 3.6 && room.loadPerC(true) < full);
        for (int i = 0; i < 600; i++) {
            room.step(ClimateBalance.STEP_TICKS);
        }
        assertEquals(full, room.loadPerC(true), 0.01);
        assertTrue(!room.settling());
    }

    @Test
    void heatCollectsHighAndColdLow() {
        ClimateRoom room = house(360, 0, 20);
        room.offsetC = 10;
        assertEquals(11.5, room.offsetAtC(5), 1e-9);
        assertEquals(8.5, room.offsetAtC(0), 1e-9);
        room.offsetC = -10;
        assertEquals(-11.5, room.offsetAtC(0), 1e-9);
        assertEquals(-8.5, room.offsetAtC(5), 1e-9);
    }
}
