package com.cio.createinteroperable.grid;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * One tick's "is this cluster fed?" verdicts, shared by every block of a multi-block appliance (CRN Advanced
 * Display boards). Without it each block of a board flooded the whole board every tick: n blocks times n cells,
 * about 260k block lookups a tick for an unpowered 16x16 board. The first block asked floods once and stores the
 * verdict for every cell it reached; the others read it. Verdicts last only for the game tick they were made in.
 * Keyed by level, so the client and the integrated server never share entries; each level's map is only touched
 * from that level's thread.
 */
public final class ClusterFeedCache {

    private static final Map<Level, Tick> LEVELS = Collections.synchronizedMap(new WeakHashMap<>());

    private ClusterFeedCache() {
    }

    private static final class Tick {
        long gameTime = Long.MIN_VALUE;
        final Map<BlockPos, Boolean> verdicts = new HashMap<>();
    }

    private static Tick current(Level level) {
        Tick tick = LEVELS.computeIfAbsent(level, l -> new Tick());
        long now = level.getGameTime();
        if (tick.gameTime != now) {
            tick.gameTime = now;
            tick.verdicts.clear();
        }
        return tick;
    }

    /** This tick's verdict for the cluster holding {@code pos}, or null when nobody has flooded it yet. */
    public static Boolean get(Level level, BlockPos pos) {
        return current(level).verdicts.get(pos);
    }

    /** Stores {@code fed} for every cell of one cluster, for the rest of this tick. */
    public static void put(Level level, Collection<BlockPos> cells, boolean fed) {
        Map<BlockPos, Boolean> verdicts = current(level).verdicts;
        for (BlockPos cell : cells) {
            verdicts.put(cell.immutable(), fed);
        }
    }
}
