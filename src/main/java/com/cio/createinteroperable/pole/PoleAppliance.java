package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.streetlight.Streetlight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * Pole-fed appliances: anything standing against a Utility Pole column (telephones, Radio
 * Telephones, Interconnects, the C:EE addon's computers, monitors and speakers) runs on the BASE's
 * streetlighting feed ({@link PoleLighting}) exactly like a Streetlight does: while the feed is
 * live it replaces the device's own supply voltage and its load is billed to the pole.
 */
public final class PoleAppliance {
    private PoleAppliance() {
    }

    /** The BASE of the pole column the block at {@code pos} stands against (any horizontal side), or null. */
    @Nullable
    public static BlockPos base(Level level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos base = PoleLighting.baseFor(level, pos, side);
            if (base != null) {
                return base;
            }
        }
        return null;
    }

    /**
     * The supply voltage the device at {@code pos} sees: the pole's feed (billing {@code watts} to it)
     * while the column's streetlighting pins are live, otherwise {@code own}.
     */
    public static double volts(Level level, BlockPos pos, double own, double watts) {
        if (level.isClientSide) {
            return own;
        }
        BlockPos base = base(level, pos);
        if (base == null) {
            return own;
        }
        double feed = PoleLighting.feedVolts(level, base);
        if (!PoleLighting.live(feed)) {
            return own;
        }
        PoleLighting.demand(level, base, pos, watts / Streetlight.RATED_POWER);
        return feed;
    }

    /** Like {@link #volts} for a fixed resistance of {@code ohms}: the bill is feed&sup2; / ohms. */
    public static double voltsAcross(Level level, BlockPos pos, double own, double ohms) {
        if (level.isClientSide) {
            return own;
        }
        BlockPos base = base(level, pos);
        double feed = base == null ? 0.0 : PoleLighting.feedVolts(level, base);
        return PoleLighting.live(feed) ? volts(level, pos, own, feed * feed / ohms) : own;
    }
}
