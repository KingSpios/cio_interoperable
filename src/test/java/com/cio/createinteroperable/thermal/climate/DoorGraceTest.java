package com.cio.createinteroperable.thermal.climate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A room that grows (a wall knocked through, a new leak) must never lose its temperature in one step: the growth waits
 * out its grace, then eases in. A room that shrinks takes its new size at once. Doors never reshape a room: an open
 * one is a link that passes heat (after its grace, eased in), a shut one stops at once, and the spaces never merge.
 */
class DoorGraceTest {
    private static Set<BlockPos> cells(int n) {
        Set<BlockPos> cells = new HashSet<>();
        for (int i = 0; i < n; i++) {
            cells.add(new BlockPos(i % 10, i / 100, (i / 10) % 10));
        }
        return cells;
    }

    /** A cooled 100-block room 10 C under a 30 C outside, held there by its cooler. */
    private static ClimateRoom cooledRoom() {
        ClimateRoom room = new ClimateRoom();
        room.cells = cells(100);
        room.holes = List.of();
        room.naturalC = 30;
        room.bounds = new AABB(0, 0, 0, 10, 1, 10);
        room.settleLeaks();
        ClimateRoom.Member member = new ClimateRoom.Member();
        member.hu = -10.0; // 1 HU/t per C x 10 C
        room.members.put(new ClimateDevice() {
            @Override
            public List<BlockPos> climateSeeds() {
                return List.of(BlockPos.ZERO);
            }

            @Override
            public BlockPos climateAnchor() {
                return BlockPos.ZERO;
            }

            @Override
            public boolean isRemoved() {
                return false;
            }
        }, member);
        room.offsetC = -10.0;
        return room;
    }

    @Test
    void growingRoomKeepsItsLoadThroughTheGrace() {
        ClimateRoom room = cooledRoom();
        room.cells = cells(400); // a door left open onto a hall four times the room
        room.bounds = new AABB(0, 0, 0, 10, 4, 10);
        room.step(ClimateBalance.STEP_TICKS);
        room.step(ClimateBalance.STEP_TICKS);
        assertEquals(100.0, room.airLoadBlocks(), 1e-9, "no growth inside the grace");
        assertEquals(-10.0, room.offsetC(), 1e-6, "the room holds its temperature");
    }

    @Test
    void doorGrowthFinishesAndTheRoomSettles() {
        ClimateRoom room = cooledRoom();
        room.cells = cells(400);
        room.bounds = new AABB(0, 0, 0, 10, 4, 10);
        room.holes = List.of(new RoomScan.Hole(RoomScan.Facing.SIDE, 28, RoomScan.Kind.SKY));
        for (int i = 0; i < 1000; i++) { // under 17 minutes of game time
            room.step(ClimateBalance.STEP_TICKS);
        }
        assertEquals(400.0, room.airLoadBlocks(), 0.0, "the eased air lands on the room's size");
        assertEquals(room.scannedLeak(true), room.leakHeating, 0.0, "the eased leak lands on the scanned one");
        assertEquals(room.offsetAtC(0), ClimateRoom.stratifiedOffsetC(room.offsetC(), 0, 3, 0), 0.0, "the span lands too");
        assertTrue(!room.settling(), "the growth is over: nothing settling");
        assertEquals(ClimateBalance.LEAK_GRACE_TICKS, room.leakGrace, "the next door gets its grace again");
    }

    @Test
    void mixProgressClimbsFromTheOldShareToSettled() {
        ClimateRoom room = cooledRoom();
        assertEquals(1.0, room.mixProgress(), 1e-9, "a settled room is done");
        room.cells = cells(400); // four times the air, nothing counted yet
        assertEquals(0.25, room.mixProgress(), 1e-9);
        double last = room.mixProgress();
        for (int i = 0; i < 100; i++) {
            room.step(ClimateBalance.STEP_TICKS);
            assertTrue(room.mixProgress() >= last - 1e-12, "it only climbs");
            last = room.mixProgress();
        }
        for (int i = 0; i < 1000; i++) {
            room.step(ClimateBalance.STEP_TICKS);
        }
        assertEquals(1.0, room.mixProgress(), 1e-9, "and lands on settled");
    }

    /** A door from {@code from} into {@code to} (null = the outside), open and past its grace. */
    private static ClimateRoom.DoorLink openDoor(ClimateRoom from, ClimateRoom to, int x) {
        ClimateRoom.DoorLink link = new ClimateRoom.DoorLink(new BlockPos(x, 64, 0));
        link.target = to == null ? ClimateRoom.DoorLink.Target.OUTSIDE : ClimateRoom.DoorLink.Target.ROOM;
        link.room = to;
        link.open = true;
        link.flowing = true;
        java.util.Map<BlockPos, ClimateRoom.DoorLink> links = new java.util.LinkedHashMap<>(from.links);
        links.put(link.door, link);
        from.links = links;
        return link;
    }

    @Test
    void anOpenDoorEasesInAndAShutOneStopsAtOnce() {
        ClimateRoom room = cooledRoom();
        ClimateRoom.DoorLink door = openDoor(room, null, 0);
        door.flowing = false; // inside its grace
        room.step(ClimateBalance.STEP_TICKS);
        assertEquals(0.0, room.linkConductance(), 0.0, "nothing passes inside the grace");
        door.flowing = true;
        for (int i = 0; i < 10; i++) {
            room.step(ClimateBalance.STEP_TICKS);
        }
        double g = room.linkConductance();
        assertTrue(g > 0 && g < 0.25 * ClimateBalance.doorLoss(), "200 ticks in, well under a quarter of the door's flow");
        assertTrue(room.offsetC() < -9.0, "and the room is still within a degree");
        door.open = false;
        door.flowing = false;
        room.step(ClimateBalance.STEP_TICKS);
        assertEquals(0.0, room.linkConductance(), 0.0, "a shut door stops at once");
    }

    @Test
    void twoSpacesShareHeatThroughAnOpenDoorAndStaySeparate() {
        // A room heated 10 C over a 10 C outside, and a passive hallway next door at the outside temperature.
        ClimateRoom room = cooledRoom();
        room.naturalC = 10;
        room.members.values().iterator().next().hu = 10.0;
        room.offsetC = 10.0;
        ClimateRoom hall = new ClimateRoom();
        hall.cells = cells(200);
        hall.holes = List.of();
        hall.naturalC = 10;
        hall.bounds = new AABB(0, 0, 0, 10, 2, 10);
        hall.settleLeaks();
        // A 2-tall door: two door blocks, each seen from both sides.
        openDoor(room, hall, 0);
        openDoor(room, hall, 1);
        openDoor(hall, room, 0);
        openDoor(hall, room, 1);
        for (int i = 0; i < 3000; i++) {
            room.step(ClimateBalance.STEP_TICKS);
            hall.step(ClimateBalance.STEP_TICKS);
        }
        // Door 2 x 0.4 = 0.8 HU/t per C; room load 1.0, hall load 2.0: 10 + 0.8 (H - R) = R, 0.8 (R - H) = 2 H.
        double door = 2 * ClimateBalance.doorLoss(), hallShare = door / (2.0 + door);
        double expectRoom = 10.0 / (1.0 + door * (1.0 - hallShare));
        assertEquals(expectRoom, room.offsetC(), 0.01, "the room loses some heat to the hall");
        assertEquals(expectRoom * hallShare, hall.offsetC(), 0.01, "the hall warms, less than the room");
        assertEquals(100, room.airBlocks(), "the room keeps its own air");
        assertEquals(200, hall.airBlocks(), "and the hall its own");
        // What flows into each side (link heat at its baseline less the conductance times its own offset) balances.
        double intoRoom = room.linkHeatHU() - room.linkConductance() * room.offsetC();
        double intoHall = hall.linkHeatHU() - hall.linkConductance() * hall.offsetC();
        assertTrue(intoRoom < 0, "heat leaves the room");
        assertEquals(0.0, intoRoom + intoHall, 1e-9, "and the hall takes in exactly that");
    }

    @Test
    void shrinkingRoomTakesItsSizeAtOnce() {
        ClimateRoom room = cooledRoom();
        room.cells = cells(50);
        room.step(ClimateBalance.STEP_TICKS);
        assertEquals(50.0, room.airLoadBlocks(), 1e-9);
    }

    @Test
    void stratificationSpanDoesNotJumpWhenTheRoomGrowsTaller() {
        ClimateRoom room = cooledRoom();
        double before = room.offsetAtC(0);
        room.bounds = new AABB(0, 0, 0, 10, 20, 10); // the flood now reaches 20 blocks up through the door
        room.step(ClimateBalance.STEP_TICKS);
        assertEquals(before, room.offsetAtC(0), 1e-6);
    }

    @Test
    void indoorHeatEasesTowardANewSample() {
        ClimateRoom room = cooledRoom();
        room.indoorKnown = true;
        room.indoorTargetC = 5.0;
        room.step(ClimateBalance.STEP_TICKS);
        assertTrue(room.indoorC > 0 && room.indoorC < 1.0, "a new sample moves the room a little, not 5 C at once");
    }
}
