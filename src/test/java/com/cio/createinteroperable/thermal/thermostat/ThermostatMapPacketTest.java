package com.cio.createinteroperable.thermal.thermostat;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The MAP tab's rooms travel as bit sets over their bounds: every cell packed must read back, and nothing else. */
class ThermostatMapPacketTest {
    @Test
    void packedCellsReadBackExactly() {
        BlockPos min = new BlockPos(-37, 60, 112);
        int sx = 13, sy = 4, sz = 9;
        Set<BlockPos> cells = new HashSet<>();
        Random random = new Random(7);
        for (int i = 0; i < 200; i++) {
            cells.add(min.offset(random.nextInt(sx), random.nextInt(sy), random.nextInt(sz)));
        }
        long[] bits = ThermostatMapPacket.Room.pack(cells, min, sx, sz);
        ThermostatMapPacket.Room room = new ThermostatMapPacket.Room(ThermostatMapPacket.Kind.FREE, "", cells.size(), 20f,
                min, sx, sy, sz, bits);
        for (int y = min.getY() - 1; y <= min.getY() + sy; y++) {
            for (int z = min.getZ() - 1; z <= min.getZ() + sz; z++) {
                for (int x = min.getX() - 1; x <= min.getX() + sx; x++) {
                    assertEquals(cells.contains(new BlockPos(x, y, z)), room.has(x, y, z), x + " " + y + " " + z);
                }
            }
        }
    }
}
