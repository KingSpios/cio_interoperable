package com.newclear.ccceaddon.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's radio propagation (reach per
 * level, height bonus, dish beams, the voxel path loss between two antennas). Signatures
 * from its 1.0.0+314b2cb jar.
 */
public final class CEERadioLink {
    /** {@link #bestHop} ran out of path-sampling budget this tick: ask again later. */
    public static final Hop BUSY = null;

    private CEERadioLink() {
    }

    /** RF watts an antenna draws at {@code level}: 0.375 / 0.421875 (small dish) / 0.75 (large) x level squared. */
    public static double wattsFor(int level, int dishSize) {
        throw new AssertionError("stub");
    }

    /** Reach of a TX antenna at {@code txWorld}: 40 (omni) or 190 (dish) blocks per level, x the height factor. */
    public static double rangeFor(ServerLevel level, int rfLevel, Vec3 txWorld, int dishSize) {
        throw new AssertionError("stub");
    }

    public static Vec3 worldPos(ServerLevel level, BlockPos pos) {
        throw new AssertionError("stub");
    }

    public static Vec3 project(ServerLevel level, Vec3 at) {
        throw new AssertionError("stub");
    }

    /** The TX/RX antenna pair with the best margin, null when none reaches, {@link #BUSY} when undecided. Axes may be null. */
    public static Hop bestHop(ServerLevel level, int rfLevel, List<Vec3> txAntennas, List<Vec3> txAxes,
                              List<Vec3> rxAntennas, List<Vec3> rxAxes) {
        throw new AssertionError("stub");
    }

    public record Hop(double margin, double distance, int tx, int rx) {
    }
}
