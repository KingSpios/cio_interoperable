package com.cio.createinteroperable.thermal.climate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Ice and snow giving way to a heater, shared by the steam radiators.
 * <ul>
 *   <li>Within {@link #NEAR_RADIUS} of a working heater's blocks (its hot surface): ice and snow go at once.</li>
 *   <li>Through the rest of the room, only while the ROOM is above 0 C: snow at once, ice after a few seconds'
 *   exposure, faster the warmer the room. Ice is solid, so the room never contains it: the cells bordering the room
 *   count too.</li>
 * </ul>
 */
public final class RoomMelt {
    public static final double NEAR_RADIUS = 4.0;
    private static final int NEAR_SWEEP_TICKS = 40;
    /** Seconds of exposure room ice needs just above 0 C, down to {@link #SECONDS_FASTEST} at {@link #FASTEST_C} and warmer. */
    private static final double SECONDS_SLOWEST = 8.0;
    private static final double SECONDS_FASTEST = 1.0;
    private static final double FASTEST_C = 20.0;

    private RoomMelt() {
    }

    /** Ticks of exposure room ice needs at room temperature {@code roomC}; {@link Integer#MAX_VALUE} at or below 0 C. */
    public static int requiredTicks(double roomC) {
        if (!(roomC > 0.0)) {
            return Integer.MAX_VALUE;
        }
        double warmth = Mth.clamp(roomC / FASTEST_C, 0.0, 1.0);
        double seconds = SECONDS_SLOWEST - warmth * (SECONDS_SLOWEST - SECONDS_FASTEST);
        return Math.max(1, (int) Math.round(seconds * 20.0));
    }

    /**
     * Whether this melt pass (one every {@code passTicks}) should also sweep around the heater. That sweep is the costly
     * part and only clears what touches a hot surface, so every {@link #NEAR_SWEEP_TICKS} is enough; staggered per heater.
     */
    public static boolean nearMeltDue(long gameTime, BlockPos heater, int passTicks) {
        return Math.floorMod(gameTime + heater.hashCode(), NEAR_SWEEP_TICKS) < passTicks;
    }

    /** Melts ice and clears snow within {@link #NEAR_RADIUS} of any of {@code seeds}; returns every position it looked at. */
    public static Set<BlockPos> meltNear(ServerLevel level, Collection<BlockPos> seeds) {
        Set<BlockPos> visited = new HashSet<>();
        int radius = (int) Math.ceil(NEAR_RADIUS);
        double radiusSq = NEAR_RADIUS * NEAR_RADIUS;
        for (BlockPos seed : seeds) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (dx * dx + dy * dy + dz * dz > radiusSq) {
                            continue;
                        }
                        BlockPos pos = seed.offset(dx, dy, dz);
                        if (!visited.add(pos)) {
                            continue;
                        }
                        BlockState state = level.getBlockState(pos);
                        if (state.is(Blocks.ICE)) {
                            level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                        } else if (isSnow(state)) {
                            level.removeBlock(pos, false);
                        }
                    }
                }
            }
        }
        return visited;
    }

    /**
     * One pass over the room and its border: snow goes, ice gains {@code elapsedTicks} of exposure in
     * {@code exposure} and turns to water once it has enough. Positions in {@code skip} are left alone.
     */
    public static void meltRoom(ServerLevel level, ClimateRoom room, Set<BlockPos> skip,
                                Map<BlockPos, Integer> exposure, int elapsedTicks) {
        // Open space is the outside: the weather melts (or doesn't) what lies there, not the room.
        int required = room.isOpen() ? Integer.MAX_VALUE : requiredTicks(room.temperatureC());
        if (required == Integer.MAX_VALUE) {
            exposure.clear();
            return;
        }
        Set<BlockPos> stillIce = new HashSet<>();
        for (BlockPos pos : room.iceAndSnow) {
            if (skip.contains(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (isSnow(state)) {
                level.removeBlock(pos, false);
                room.noteBlockChange();
                continue;
            }
            if (!state.is(Blocks.ICE)) {
                continue;
            }
            stillIce.add(pos);
            int ticks = exposure.getOrDefault(pos, 0) + elapsedTicks;
            if (ticks >= required) {
                level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                room.noteBlockChange();
            } else {
                exposure.put(pos, ticks);
            }
        }
        exposure.keySet().retainAll(stillIce);
    }

    public static boolean isSnow(BlockState state) {
        return state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK);
    }
}
