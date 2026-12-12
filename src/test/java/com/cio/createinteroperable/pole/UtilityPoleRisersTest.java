package com.cio.createinteroperable.pole;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The built-in wire riser's node ids and the layout bits that hold it. */
class UtilityPoleRisersTest {
    @Test
    void idsAreUniqueAndClearOfThePoleOwn() {
        Set<Integer> ids = new HashSet<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int pin = 0; pin < UtilityPoleRisers.PINS; pin++) {
                for (int id : new int[]{UtilityPoleRisers.foot(side, pin), UtilityPoleRisers.head(side, pin)}) {
                    assertTrue(ids.add(id), "duplicate " + id);
                    assertTrue(UtilityPoleRisers.isRiserNode(id));
                    assertEquals(UtilityPoleRisers.PIN_NAMES[pin], UtilityPoleRisers.pinName(id));
                }
                assertFalse(UtilityPoleRisers.isHead(UtilityPoleRisers.foot(side, pin)));
                assertTrue(UtilityPoleRisers.isHead(UtilityPoleRisers.head(side, pin)));
            }
            assertFalse(UtilityPoleRisers.isRiserNode(UtilityPoleNodes.hanger(side)));
            assertFalse(UtilityPoleRisers.isRiserNode(UtilityPoleNodes.poleMount(side)));
        }
        for (int id : UtilityPoleNodes.POLE_IDS) {
            assertFalse(UtilityPoleRisers.isRiserNode(id), "pole id " + id);
        }
    }

    @Test
    void risersSurviveSaveAndEverySegment() {
        UtilityPoleLayout layout = UtilityPoleLayout.EMPTY.withRiser(Direction.SOUTH, true).withRiser(Direction.EAST, true);
        UtilityPoleLayout loaded = UtilityPoleLayout.load(layout.save());
        assertEquals(layout, loaded);
        for (UtilityPoleSegment segment : UtilityPoleSegment.values()) {
            assertEquals(layout.risers(), layout.keptBy(segment).risers());
        }
        assertFalse(loaded.withRiser(Direction.SOUTH, false).hasRiser(Direction.SOUTH));
        assertTrue(loaded.withConnectorPin(Direction.NORTH, 0, true).hasRiser(Direction.EAST));
    }

    @Test
    void pinLadderSurvivesSaveAndEverySegment() {
        UtilityPoleLayout layout = UtilityPoleLayout.EMPTY.withRiser(Direction.SOUTH, true).withPinLadder(Direction.Axis.X, 2);
        UtilityPoleLayout loaded = UtilityPoleLayout.load(layout.save());
        assertEquals(layout, loaded);
        assertEquals(Direction.Axis.X, loaded.pinLadderAxis());
        assertTrue(loaded.pinLadderOn(Direction.EAST) && loaded.pinLadderOn(Direction.WEST));
        assertFalse(loaded.pinLadderOn(Direction.NORTH));
        for (UtilityPoleSegment segment : UtilityPoleSegment.values()) {
            assertEquals(layout.pinLadder(), layout.keptBy(segment).pinLadder());
        }
        assertEquals(layout.pinLadder(), loaded.withRiser(Direction.NORTH, true).pinLadder());
        assertEquals(null, loaded.withPinLadder(null, 0).pinLadderAxis());
        assertEquals(Direction.Axis.Z, UtilityPolePinLadders.axisFor(Direction.EAST));
        assertEquals(Direction.Axis.X, UtilityPolePinLadders.axisFor(Direction.NORTH));
    }

    /** Power Grid's terminal order holds every riser pin once, and each pin's click box holds the pin, inside the block across. */
    @Test
    void powerGridTerminalsCoverEveryPin() {
        Set<Integer> ids = new HashSet<>();
        for (int id : UtilityPoleRisers.IDS) {
            assertTrue(UtilityPoleRisers.isRiserNode(id), "not a riser pin " + id);
            assertTrue(ids.add(id), "duplicate " + id);
            AABB box = UtilityPoleRisers.box(id);
            Vec3 pin = UtilityPoleRisers.at(id);
            assertTrue(box.contains(pin), "box of " + id + " misses its pin");
            assertTrue(box.minX >= -1e-9 && box.maxX <= 1 + 1e-9 && box.minZ >= -1e-9 && box.maxZ <= 1 + 1e-9, "box of " + id + " leaves the block");
        }
        assertEquals(4 * 2 * UtilityPoleRisers.PINS, ids.size());
    }
}
