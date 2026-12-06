package com.cio.createinteroperable.api;

import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.streetlight.Streetlight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * Power from a Utility Pole's lighting feed (the BASE's top nubs), the way CIO's Streetlight draws it.
 * Loads are counted in lamp-equivalents of {@link #LAMP_WATTS} at 120 V.
 */
public final class PoleLightingApi {
    /** Power of one lamp-equivalent on the feed. */
    public static final double LAMP_WATTS = Streetlight.RATED_POWER;

    private PoleLightingApi() {
    }

    /** The BASE of the pole a device facing {@code facing} hangs on (the pole is behind it), or null. */
    @Nullable
    public static BlockPos baseBehind(Level level, BlockPos device, Direction facing) {
        return PoleLighting.baseBehind(level, device, facing);
    }

    /** The feed's voltage at that BASE (0 when unfed or {@code base} is null). */
    public static double feedVolts(Level level, @Nullable BlockPos base) {
        return PoleLighting.feedVolts(level, base);
    }

    /** The device at {@code at} draws {@code lamps} lamp-equivalents from the BASE this tick. Call every tick it is on. */
    public static void demand(Level level, BlockPos base, BlockPos at, double lamps) {
        PoleLighting.demand(level, base, at, lamps);
    }
}
