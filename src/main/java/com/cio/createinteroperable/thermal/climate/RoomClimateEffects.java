package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.thermal.RoomClimateComparison;
import com.cio.createinteroperable.thermal.coldsweat.ColdSweatChillEffect;
import com.cio.createinteroperable.thermal.coldsweat.ColdSweatWarmthEffect;
import com.cio.createinteroperable.thermal.coldsweat.ColdSweatWorldTemp;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a room does to the living things in it, with Cold Sweat installed. Callers check
 * {@code Mods.COLD_SWEAT.present()} first; only then is this class (and the Cold Sweat types behind it) loaded.
 *
 * <p>Calls the existing {@link ColdSweatWarmthEffect} / {@link ColdSweatChillEffect} unchanged, only from one place
 * now: once per entity per {@link ClimateBalance#STEP_TICKS}, with the ROOM's offset plus any device surfaces it stands
 * at, plus any steam-jet {@link SpotWarmth}. That also closes those classes' "last source wins" gap: the sum is applied
 * once, not each source in turn. This is the Cold Sweat twin of {@code LsoRoomClimateModifier}: room offset + surface
 * as the world part, spot warmth on top, and never the room's {@code indoorC} (Cold Sweat already warms every entity
 * by its own block heat and Hearths).</p>
 */
final class RoomClimateEffects {
    /** Reapplied every step, so it only has to outlast one (same as the old per-device effects). */
    private static final int EFFECT_DURATION_TICKS = 60;
    /** Below this (C) nothing is applied: a room at its natural temperature does nothing to anyone. */
    private static final double MIN_EFFECT_C = 0.05;

    private RoomClimateEffects() {
    }

    static void apply(ServerLevel level, List<ClimateRoom> rooms, Collection<ClimateDevice> devices) {
        Map<LivingEntity, double[]> felt = new IdentityHashMap<>();
        for (ClimateRoom room : rooms) {
            if (room.removed || Double.isNaN(room.naturalC)) {
                continue;
            }
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, room.bounds.inflate(1))) {
                if (!room.holdsEntityAt(entity.blockPosition())) {
                    continue;
                }
                // {delta C, inside C, natural C}
                // The offset at the entity's height: warmer near the ceiling of a heated room, colder near the floor of a cooled one.
                double offset = room.offsetAtC(entity.blockPosition().getY());
                felt.put(entity, new double[] {offset, room.naturalC + offset, room.naturalC});
            }
        }
        // Right at a device's surface counts too, inside a room or not (a radiator end poking through a wall).
        for (ClimateDevice device : new ArrayList<>(devices)) {
            if (device.isRemoved()) {
                continue;
            }
            BlockPos anchor = device.climateAnchor();
            AABB near = new AABB(anchor).inflate(ClimateBalance.SURFACE_RADIUS + 1);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, near)) {
                felt.computeIfAbsent(entity, e -> {
                    double natural = RoomClimates.naturalTemperatureC(level, e.blockPosition());
                    return new double[] {0.0, natural, natural};
                });
            }
        }
        // A steam leak / open pipe, inside a room or not: added on top, as Legendary Survival Overhaul's player influence.
        for (LivingEntity entity : SpotWarmth.warmedIn(level)) {
            felt.computeIfAbsent(entity, e -> {
                double natural = RoomClimates.naturalTemperatureC(level, e.blockPosition());
                return new double[] {0.0, natural, natural};
            });
        }
        for (Map.Entry<LivingEntity, double[]> entry : felt.entrySet()) {
            LivingEntity entity = entry.getKey();
            double[] reading = entry.getValue();
            double surface = RoomClimates.surfaceOffsetCAt(level, entity.blockPosition());
            double spot = SpotWarmth.offsetC(entity);
            double delta = reading[0] + surface + spot;
            if (Math.abs(delta) < MIN_EFFECT_C) {
                continue;
            }
            double inside = reading[1] + surface + spot;
            double natural = reading[2];
            double deltaMc = ColdSweatWorldTemp.celsiusToMc(delta);
            if (delta > 0) {
                ColdSweatWarmthEffect.apply(entity, deltaMc, EFFECT_DURATION_TICKS,
                        spot > 0.0 || RoomClimateComparison.warmthLivable(inside, natural));
            } else {
                ColdSweatChillEffect.apply(entity, deltaMc, EFFECT_DURATION_TICKS,
                        RoomClimateComparison.chillLivable(inside, natural));
            }
        }
    }

    /** Cold Sweat's warm_air / cold_air drifting through the room (same density as its own Hearth: one per 100 blocks). */
    static void tickParticles(ServerLevel level, ClimateRoom room) {
        RoomAirParticles.tick(level, room, ColdSweatWarmthEffect::spawnAirParticle, ColdSweatChillEffect::spawnAirParticle);
    }
}
