package com.cio.createinteroperable.thermal.climate;

import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The EFFECTS settings: what each keeps, and that REDUCED sends a quarter on average, single puffs included. */
class RoomParticlesTest {
    @Test
    void sharesPerSetting() {
        assertEquals(1f, RoomParticles.FULL.roomAir);
        assertEquals(1f, RoomParticles.FULL.venters);
        assertEquals(0f, RoomParticles.VENTERS.roomAir);
        assertEquals(1f, RoomParticles.VENTERS.venters);
        assertEquals(0f, RoomParticles.NONE.roomAir);
        assertEquals(0f, RoomParticles.NONE.venters);
        assertEquals(RoomParticles.FULL, RoomParticles.byId(99));
        assertEquals(RoomParticles.VENTERS, RoomParticles.byName("venters"));
    }

    @Test
    void reducedIsAQuarterOnAverage() {
        RandomSource random = RandomSource.create(42);
        for (int full : new int[]{1, 3, 4, 8, 37}) {
            long sent = 0;
            int runs = 40_000;
            for (int i = 0; i < runs; i++) {
                sent += RoomParticles.scaled(full, RoomParticles.REDUCED.roomAir, random);
            }
            double ratio = sent / (double) (full * (long) runs);
            assertTrue(Math.abs(ratio - 0.25) < 0.01, full + " puffs: " + ratio);
        }
        assertEquals(5, RoomParticles.scaled(5, 1f, random));
        assertEquals(0, RoomParticles.scaled(5, 0f, random));
    }
}
