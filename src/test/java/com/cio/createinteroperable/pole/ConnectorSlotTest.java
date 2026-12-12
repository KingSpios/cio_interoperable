package com.cio.createinteroperable.pole;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Height-picked connector pins on a MID, and old worlds' pin counts read as slots. */
class ConnectorSlotTest {
    private static final int ALL = 0b11111;

    @Test
    void clickHeightPicksTheSlot() {
        assertEquals(0, UtilityPoleNodes.connectorSlotAt(15 / 16.0, ALL)); // top -> L1
        assertEquals(2, UtilityPoleNodes.connectorSlotAt(8 / 16.0, ALL));
        assertEquals(4, UtilityPoleNodes.connectorSlotAt(1 / 16.0, ALL)); // bottom -> L5
    }

    @Test
    void takenSlotFallsToTheNearestFreeOne() {
        int free = ALL & ~0b00001; // top taken
        assertEquals(1, UtilityPoleNodes.connectorSlotAt(15 / 16.0, free));
        assertEquals(-1, UtilityPoleNodes.connectorSlotAt(0.5, 0));
    }

    @Test
    void legacyCountsBecomeTopSlots() {
        CompoundTag tag = new CompoundTag();
        // Old format: 3 bits a side; side 0 (south) had 2 pins, side 3 (east) had 5.
        tag.putInt("ConnectorPins", 2 | 5 << 9);
        UtilityPoleLayout layout = UtilityPoleLayout.load(tag);
        assertEquals(0b00011, layout.connectorPinMask(Direction.SOUTH));
        assertEquals(0b11111, layout.connectorPinMask(Direction.EAST));
        assertEquals(0, layout.connectorPinMask(Direction.WEST));

        UtilityPoleLayout gap = layout.withConnectorPin(Direction.WEST, 4, true);
        assertTrue(gap.hasConnectorPin(Direction.WEST, 4));
        assertFalse(gap.hasConnectorPin(Direction.WEST, 0));
        assertEquals(gap, UtilityPoleLayout.load(gap.save()));
        assertEquals(8, gap.connectorCount());
    }
}
