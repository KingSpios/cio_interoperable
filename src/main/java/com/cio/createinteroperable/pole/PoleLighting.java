package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.streetlight.Streetlight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The street-lighting feed of a Utility Pole column, grid-neutral so either
 * grid's Streetlight can hang on either grid's pole.
 *
 * <p>The BASE's two top nubs ({@link #PIN_1}, {@link #PIN_2}) are the
 * streetlighting pins. Each tick the BASE's grid side {@link #publish}es the
 * voltage across them and loads them with one {@link Streetlight#LAMP_RESISTANCE}
 * per lamp that asked for power ({@link #load}). A Streetlight hung on any block
 * of that column finds the BASE ({@link #baseFor}); while the published voltage
 * strikes a lamp ({@link #live}) it runs on that voltage instead of its own pins
 * and says so with {@link #demand}.</p>
 */
public final class PoleLighting {
    /** The streetlighting pins: the junction box's top nubs, left and right. */
    public static final int PIN_1 = UtilityPoleNodes.baseNub(3, false);
    public static final int PIN_2 = UtilityPoleNodes.baseNub(3, true);
    /** A published voltage or a lamp's request goes stale after this many ticks. */
    private static final long STALE_TICKS = 5;
    /** The tallest column searched for its BASE. */
    private static final int MAX_COLUMN = 64;

    private static final Map<Level, Map<BlockPos, Feed>> FEEDS = Collections.synchronizedMap(new WeakHashMap<>());

    private static final class Feed {
        volatile double volts;
        volatile long publishedAt = Long.MIN_VALUE / 2;
        /** Per lamp: when it last asked, and its load in lamp-equivalents (one = one Streetlight). */
        final Map<BlockPos, Demand> demands = new ConcurrentHashMap<>();
    }

    private record Demand(long at, double lamps) {
    }

    private PoleLighting() {
    }

    public static boolean isLightingPin(int id) {
        return id == PIN_1 || id == PIN_2;
    }

    private static Feed feed(Level level, BlockPos base) {
        return FEEDS.computeIfAbsent(level, l -> new ConcurrentHashMap<>()).computeIfAbsent(base.immutable(), p -> new Feed());
    }

    @Nullable
    private static Feed existing(Level level, BlockPos base) {
        Map<BlockPos, Feed> feeds = FEEDS.get(level);
        return feeds == null ? null : feeds.get(base);
    }

    // --- Pole side ----------------------------------------------------

    /** The BASE at {@code base} measured {@code volts} across its streetlighting pins this tick. */
    public static void publish(Level level, BlockPos base, double volts) {
        Feed feed = feed(level, base);
        feed.volts = Double.isFinite(volts) ? volts : 0.0;
        feed.publishedAt = level.getGameTime();
    }

    /**
     * The load on the BASE at {@code base} right now, in lamp-equivalents: each Streetlight
     * counts one, other devices (a Traffic Signal) their own share ({@link #demand(Level, BlockPos, BlockPos, double)}).
     */
    public static double load(Level level, BlockPos base) {
        Feed feed = existing(level, base);
        if (feed == null) {
            return 0;
        }
        long now = level.getGameTime();
        double total = 0;
        for (Iterator<Map.Entry<BlockPos, Demand>> it = feed.demands.entrySet().iterator(); it.hasNext(); ) {
            Demand demand = it.next().getValue();
            if (now - demand.at() > STALE_TICKS) {
                it.remove();
            } else {
                total += demand.lamps();
            }
        }
        return total;
    }

    /** The resistance the lighting pins see for {@code lamps} lamp-equivalents in parallel. */
    public static double loadResistance(double lamps) {
        return Streetlight.LAMP_RESISTANCE / Math.max(0.01, lamps);
    }

    // --- Lamp side ----------------------------------------------------

    /**
     * The BASE of the Utility Pole column a lamp at {@code lamp} hangs on (its
     * mount end, {@code facing}, against a pole block), or null.
     */
    @Nullable
    public static BlockPos baseFor(Level level, BlockPos lamp, Direction facing) {
        // Every lamp and pole appliance asks this every tick; the answer only moves when a pole block changes
        // (PoleChanges), so it is cached per level until the epoch moves. An unloaded neighbour is never read
        // (that would load its chunk synchronously) and never cached, so it is asked again once loaded.
        BaseCache cache = BASES.computeIfAbsent(level, l -> new BaseCache());
        int epoch = PoleChanges.epoch();
        if (cache.epoch != epoch) {
            cache.bases.clear();
            cache.epoch = epoch;
        }
        BaseKey key = new BaseKey(lamp.asLong(), facing);
        BlockPos cached = cache.bases.get(key);
        if (cached != null) {
            return cached == NO_BASE ? null : cached;
        }
        BlockPos pole = lamp.relative(facing);
        if (!level.isLoaded(pole)) {
            return null;
        }
        BlockPos base = findBase(level, pole);
        cache.bases.put(key, base == null ? NO_BASE : base);
        return base;
    }

    private record BaseKey(long lamp, Direction facing) {
    }

    private static final class BaseCache {
        volatile int epoch = Integer.MIN_VALUE;
        final Map<BaseKey, BlockPos> bases = new ConcurrentHashMap<>();
    }

    private static final Map<Level, BaseCache> BASES = Collections.synchronizedMap(new WeakHashMap<>());
    /** Cached "no pole here" (a ConcurrentHashMap can't hold null). */
    private static final BlockPos NO_BASE = new BlockPos(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);

    @Nullable
    private static BlockPos findBase(Level level, BlockPos pole) {
        BlockPos pos = pole;
        if (!(level.getBlockState(pos).getBlock() instanceof UtilityPoleBlock)) {
            return null;
        }
        for (int i = 0; i < MAX_COLUMN; i++) {
            BlockPos below = pos.below();
            if (!level.isLoaded(below) || !(level.getBlockState(below).getBlock() instanceof UtilityPoleBlock)) {
                break;
            }
            pos = below;
        }
        BlockState state = level.getBlockState(pos);
        return state.hasProperty(UtilityPoleBlock.SEGMENT) && state.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.BASE
                ? pos : null;
    }

    /** The voltage last published by the BASE at {@code base}; 0 when none or stale. */
    public static double feedVolts(Level level, @Nullable BlockPos base) {
        Feed feed = base == null ? null : existing(level, base);
        if (feed == null || level.getGameTime() - feed.publishedAt > STALE_TICKS) {
            return 0.0;
        }
        return feed.volts;
    }

    /** Whether a feed at {@code volts} powers the lamps: enough to strike them. */
    public static boolean live(double volts) {
        return volts >= Streetlight.STRIKE_VOLTAGE;
    }

    /** Every device currently drawing from a live feed in {@code level}, with the voltage it gets. */
    public static Map<BlockPos, Double> fedDevices(Level level) {
        Map<BlockPos, Feed> feeds = FEEDS.get(level);
        Map<BlockPos, Double> out = new java.util.HashMap<>();
        if (feeds == null) {
            return out;
        }
        long now = level.getGameTime();
        for (Map.Entry<BlockPos, Feed> entry : feeds.entrySet()) {
            Feed feed = entry.getValue();
            double volts = now - feed.publishedAt > STALE_TICKS ? 0.0 : feed.volts;
            if (!live(volts)) {
                continue;
            }
            for (Map.Entry<BlockPos, Demand> demand : feed.demands.entrySet()) {
                if (now - demand.getValue().at() <= STALE_TICKS) {
                    out.put(demand.getKey(), volts);
                }
            }
        }
        return out;
    }

    /** The lamp at {@code lamp} draws from the BASE at {@code base} this tick. */
    public static void demand(Level level, BlockPos base, BlockPos lamp) {
        demand(level, base, lamp, 1.0);
    }

    /** A device at {@code at} draws {@code lamps} lamp-equivalents ({@link Streetlight#RATED_POWER} each at 120 V) this tick. */
    public static void demand(Level level, BlockPos base, BlockPos at, double lamps) {
        feed(level, base).demands.put(at.immutable(), new Demand(level.getGameTime(), lamps));
    }

    /**
     * The BASE of the Utility Pole column a device with its back to a pole hangs on: the pole is
     * behind it ({@code facing} is the way the device faces), e.g. a Traffic Signal on its bracket.
     */
    @Nullable
    public static BlockPos baseBehind(Level level, BlockPos device, Direction facing) {
        return baseFor(level, device, facing.getOpposite());
    }
}
