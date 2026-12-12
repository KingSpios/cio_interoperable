package com.cio.createinteroperable.streetlight;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * When the streetlights' AUTO mode wants the lamps lit: evening, night, a thunderstorm.
 * A plain function of the world's own clock, read straight from the level each time
 * (a few field reads, nothing to cache). No local light level is looked at, so a lamp
 * under a roof follows the same clock as one in the open.
 *
 * <p>Dark means: the dimension has no sky (Nether, End), or it is thundering (plain rain does
 * not count), or the day time is from sunset ({@link #EVENING}) up to just before sunrise ({@link #DAWN}).</p>
 *
 * <p>Each lamp sees the day clock {@code delay(pos)} ticks late (0 to {@link #MAX_DELAY} - 1,
 * fixed by its position), so a street lights up and goes out lamp by lamp rather than every light
 * block changing on one tick. Thunder is not delayed.</p>
 */
public final class NightClock {
    /** Day time (of 24000) at which the evening starts: the sun reaches the horizon. */
    static final long EVENING = 12000;
    /** Day time at which the lamps go out again, just before sunrise. */
    static final long DAWN = 23500;
    static final int MAX_DELAY = 100;

    private NightClock() {
    }

    /** Whether the lamp at {@code pos} should count as in the dark right now. */
    public static boolean dark(Level level, BlockPos pos) {
        if (!level.dimensionType().hasSkyLight() || level.isThundering()) {
            return true;
        }
        long time = Math.floorMod(level.getDayTime() - delay(pos), 24000L);
        return time >= EVENING && time < DAWN;
    }

    /** 0 .. {@link #MAX_DELAY} - 1 ticks, fixed per position. */
    static int delay(BlockPos pos) {
        long h = pos.asLong() * 0x9E3779B97F4A7C15L;
        return (int) ((h >>> 33) % MAX_DELAY);
    }
}
