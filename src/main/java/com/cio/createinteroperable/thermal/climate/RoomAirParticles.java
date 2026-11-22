package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.CIOParticles;
import com.cio.createinteroperable.thermal.RoomClimateComparison;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * Air drifting through a room that is noticeably warmer or colder than outside: one puff per 100 cells each tick, at
 * least one, scaled by the room's {@link RoomParticles} setting. Which particle it is depends on the temperature mod in
 * use, through {@link Spawner}.
 */
final class RoomAirParticles {
    @FunctionalInterface
    interface Spawner {
        void spawn(ServerLevel level, double x, double y, double z, double xMotion, double zMotion);
    }

    private RoomAirParticles() {
    }

    /** One tick of {@code room} with CIO's own warm and cold air. */
    static void tick(ServerLevel level, ClimateRoom room) {
        tick(level, room,
                (l, x, y, z, xMotion, zMotion) -> l.sendParticles(CIOParticles.ROOM_WARM_AIR.get(), x, y, z, 0, xMotion, 0.0, zMotion, 1.0),
                (l, x, y, z, xMotion, zMotion) -> l.sendParticles(CIOParticles.ROOM_COLD_AIR.get(), x, y, z, 0, xMotion, 0.0, zMotion, 1.0));
    }

    static void tick(ServerLevel level, ClimateRoom room, Spawner hot, Spawner cold) {
        if (!room.playersNear || room.removed || room.cells.isEmpty() || Double.isNaN(room.naturalC)) {
            return;
        }
        RoomClimateComparison.RoomParticle particle =
                RoomClimateComparison.particleFor(room.temperatureC(), room.naturalC);
        if (particle == RoomClimateComparison.RoomParticle.NONE) {
            return;
        }
        // The thermostat's EFFECTS tab: a quarter, venters only or nothing (Cold Sweat's particles too: they're sent here).
        int count = RoomParticles.scaled(Math.max(1, room.cells.size() / 100), room.particles(level.getGameTime()).roomAir,
                level.random);
        if (count == 0) {
            return;
        }
        Spawner spawner = particle == RoomClimateComparison.RoomParticle.HOT ? hot : cold;
        List<BlockPos> cells = room.cellList;
        for (int i = 0; i < count; i++) {
            BlockPos pos = cells.get(level.random.nextInt(cells.size()));
            double x = pos.getX() + level.random.nextDouble();
            double y = pos.getY() + level.random.nextDouble();
            double z = pos.getZ() + level.random.nextDouble();
            double xMotion = level.random.nextDouble() / 20 - 0.025;
            double zMotion = level.random.nextDouble() / 20 - 0.025;
            spawner.spawn(level, x, y, z, xMotion, zMotion);
        }
    }
}
