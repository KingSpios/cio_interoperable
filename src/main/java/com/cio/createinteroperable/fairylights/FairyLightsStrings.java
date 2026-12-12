package com.cio.createinteroperable.fairylights;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side: the Fairy Lights hanging-lights strings that ticked lately, as each reports itself
 * every tick ({@code mixin.fairylights.FairyLightsHangingLightsMixin}), only while
 * {@link FairyLightsPower#requirePower()}. The grid sides read this; nothing here needs a grid mod.
 *
 * <p>A string's end is the block its fastener point lies in ({@link #endOf}): the fence or pole a
 * knot is tied to, or the wall fastener's own block. Strings that share that block share the end.</p>
 */
public final class FairyLightsStrings {
    /** A string as last reported. */
    public static final class Live {
        public final UUID id;
        public Vec3 from;
        public Vec3 to;
        /** Electric lamps (flame lanterns not counted: they draw nothing). */
        public int lamps;
        public int flames;
        public boolean on;
        public long seen;
        WeakReference<FairyLightsString> handle;

        Live(UUID id) {
            this.id = id;
        }

        public BlockPos fromEnd() {
            return endOf(from);
        }

        public BlockPos toEnd() {
            return endOf(to);
        }

        public double length() {
            return from.distanceTo(to);
        }

        /** The live string object, if it is still loaded. */
        @Nullable
        public FairyLightsString handle() {
            return handle == null ? null : handle.get();
        }
    }

    private static final Map<Level, Map<UUID, Live>> LIVE = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Whether a string end at this block belongs to Power Grid (a CPG Utility Pole, set by the Power
     * Grid side when it loads). A string with such an end is Power Grid's; the Electro Energetics
     * side leaves it alone, so no string ever takes both grids.
     */
    public static volatile java.util.function.BiPredicate<Level, BlockPos> powerGridEnd = (level, pos) -> false;

    private FairyLightsStrings() {
    }

    public static BlockPos endOf(Vec3 point) {
        return BlockPos.containing(point);
    }

    /** A hanging-lights string ticked (server). Dynamic strings and ones not yet laid out are ignored. */
    public static void report(FairyLightsString string, int lamps, int flames, boolean on) {
        Level level = string.cio$level();
        Vec3 from = string.cio$from(), to = string.cio$to();
        if (level == null || level.isClientSide || from == null || to == null || string.cio$dynamic()) {
            return;
        }
        Live live = LIVE.computeIfAbsent(level, l -> new ConcurrentHashMap<>()).computeIfAbsent(string.cio$id(), Live::new);
        live.from = from;
        live.to = to;
        live.lamps = lamps;
        live.flames = flames;
        live.on = on;
        live.seen = level.getGameTime();
        live.handle = new WeakReference<>(string);
    }

    /** Set by a grid side that drains {@link #drainGone} (Electro Energetics); otherwise nothing is queued. */
    public static volatile boolean collectGone;

    /** Strings gone for good since the grid sides last looked ({@link #drainGone}), per level. */
    private static final Map<Level, java.util.Queue<UUID>> GONE = Collections.synchronizedMap(new WeakHashMap<>());

    /** The string is gone for good (cut, broken, or removed with its fastener). */
    public static void removed(Level level, UUID id) {
        if (level == null || level.isClientSide) {
            return;
        }
        Map<UUID, Live> strings = LIVE.get(level);
        if (strings != null) {
            strings.remove(id);
        }
        if (collectGone) {
            GONE.computeIfAbsent(level, l -> new java.util.concurrent.ConcurrentLinkedQueue<>()).add(id);
        }
    }

    /** The strings gone for good in {@code level} since the last call; the grid side takes their nodes and wires out at once. */
    public static java.util.List<UUID> drainGone(Level level) {
        java.util.Queue<UUID> queue = GONE.get(level);
        if (queue == null || queue.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<UUID> gone = new java.util.ArrayList<>();
        for (UUID id; (id = queue.poll()) != null; ) {
            gone.add(id);
        }
        return gone;
    }

    /** Every string reported in {@code level} (some may since have unloaded; check {@link Live#seen}). */
    public static Collection<Live> in(Level level) {
        Map<UUID, Live> strings = LIVE.get(level);
        return strings == null ? java.util.List.of() : strings.values();
    }

    @Nullable
    public static Live get(Level level, UUID id) {
        Map<UUID, Live> strings = LIVE.get(level);
        return strings == null ? null : strings.get(id);
    }
}
