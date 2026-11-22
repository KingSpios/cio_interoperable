package com.cio.createinteroperable.thermal.climate;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Short-lived warmth on living things standing at a point source (a steam leak, an open steam pipe). The strongest live
 * source wins; sources don't stack. Server thread only.
 *
 * <p>Both temperature mods read it the same way, ON TOP of the room: Legendary Survival Overhaul as player influence,
 * Cold Sweat through {@link RoomClimateEffects}, which adds it to the room offset and applies the sum once. (Before,
 * the Cold Sweat path applied a leak as its own modifier, which replaced the room's and was replaced back a second
 * later: the reading jumped between the two.)</p>
 */
public final class SpotWarmth {
    /** A steam jet: 25 C (1 Cold Sweat unit). */
    public static final double STEAM_JET_C = 25.0;

    private record Spot(double degreesC, long untilTick) {
    }

    private static final Map<LivingEntity, Spot> ACTIVE = new WeakHashMap<>();

    private SpotWarmth() {
    }

    /** Warms every living thing in {@code area} by {@code degreesC} for {@code ticks}. */
    public static void warm(ServerLevel level, AABB area, double degreesC, int ticks) {
        long now = level.getGameTime();
        Spot fresh = new Spot(degreesC, now + ticks);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area)) {
            ACTIVE.merge(entity, fresh, (old, next) -> old.untilTick >= now && old.degreesC > next.degreesC ? old : next);
        }
    }

    /** The warmth on {@code entity} right now, C; 0 on the client. */
    public static double offsetC(LivingEntity entity) {
        if (entity.level().isClientSide()) {
            return 0.0;
        }
        Spot spot = ACTIVE.get(entity);
        if (spot == null) {
            return 0.0;
        }
        if (entity.level().getGameTime() > spot.untilTick) {
            ACTIVE.remove(entity);
            return 0.0;
        }
        return spot.degreesC;
    }

    /** Whether anything is being warmed (cheap; may count an expired spot until it is next read). */
    static boolean anyActive() {
        return !ACTIVE.isEmpty();
    }

    /** The living things in {@code level} warmed right now. */
    static List<LivingEntity> warmedIn(ServerLevel level) {
        List<LivingEntity> warmed = new ArrayList<>();
        for (LivingEntity entity : new ArrayList<>(ACTIVE.keySet())) {
            if (entity.level() == level && !entity.isRemoved() && offsetC(entity) > 0.0) {
                warmed.add(entity);
            }
        }
        return warmed;
    }
}
