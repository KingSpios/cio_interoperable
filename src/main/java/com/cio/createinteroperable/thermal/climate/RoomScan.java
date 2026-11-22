package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The flood fill behind a room: from the devices' own blocks out through every cell air can move through, in two
 * bounded passes, so a cave under a house is never scanned in full.
 *
 * <ul>
 *   <li><b>Barriers.</b> A cell stops the fill when its collision shape covers the whole face being crossed: walls,
 *   glass panes across the way, slabs and carpets for vertical travel. Tags {@link #BARRIER} / {@link #PASSABLE}
 *   override the shape test (pipes are barriers by default, so a pipe through a wall is not a hole in it).</li>
 *   <li><b>Plugs.</b> {@link ClimatePlugs}: doors / trapdoors / fence gates (Dramatic Doors' too), open or shut, and
 *   Mythrais roofs and Advanced Chimneys chimneys seal their cell whatever their shape. The openable ones on the
 *   room's edge are listed in {@link Result#plugs()}: each is a {@linkplain ClimateRoom.DoorLink door link} to the
 *   space on its other side.</li>
 *   <li><b>Home pass, upward.</b> From each device the fill drops straight down to the floor, then spreads through
 *   everything at or above that floor: up stairwells, into the floors above. A cell that sees the sky is not part of
 *   the room: each face the room shares with one is a leak face (a hole in the roof, an open window).</li>
 *   <li><b>Floor pass, downward.</b> Every open cell just under the home floor (a stairwell going down, a hole in the
 *   ground) is grouped into openings. Behind each opening a second, separately capped fill looks for the space below:
 *   if it closes within the cap (a cellar, the storey below) it joins the room; if not, it is a huge space, like a
 *   cave, and the opening becomes a major hole of its own size. A huge space is remembered for
 *   {@link ClimateBalance#KNOWN_HUGE_TTL_TICKS} (see {@link KnownHuge}) so opening and closing a trapdoor over it
 *   doesn't scan the cave again.</li>
 *   <li><b>Holes.</b> Leak faces are grouped into {@link Hole}s by touching cells, each with its area, the way it
 *   faces and whether it is major (3x3 or bigger, or into a huge space). Running past the home cap or the reach makes
 *   one more major, sideways hole.</li>
 * </ul>
 */
public final class RoomScan {
    public static final TagKey<Block> BARRIER = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(CreateInteroperable.ID, "climate_barrier"));
    public static final TagKey<Block> PASSABLE = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(CreateInteroperable.ID, "climate_passable"));

    private static final double[] SAMPLES = {0.125, 0.375, 0.625, 0.875};

    /** Which way a hole lets air out of the room. */
    public enum Facing { UP, DOWN, SIDE }

    /** What lies past a hole. */
    public enum Kind {
        /** Open sky. */
        SKY,
        /** A space too big to scan (a cave), or past the room's reach. */
        HUGE
    }

    /** One opening out of the room. */
    public record Hole(Facing facing, int area, Kind kind) {
        public boolean major() {
            return kind == Kind.HUGE || area >= ClimateBalance.MAJOR_HOLE_AREA;
        }
    }

    /**
     * One place air gets out, for showing the player where: the cell past the room's edge it escapes into, the way it
     * goes from the room ({@code null} when the room just stops there: it ran past what one scan follows), and what
     * lies past it.
     */
    public record Leak(BlockPos cell, @Nullable Direction from, Kind kind) {
    }

    /** At most this many leaks are kept per room, for the map and the in-world overlay. */
    public static final int MAX_LEAKS = 256;

    /** The scanned room. {@code cells} includes the devices' own blocks. */
    public record Result(Set<BlockPos> cells, List<Hole> holes, List<BlockPos> plugs, AABB bounds, int visited,
                         Map<BlockPos, BlockState> indoorSources, List<BlockPos> iceAndSnow, List<BlockPos> waterSources,
                         List<Leak> leaks) {
        public int leakFaces() {
            int sum = 0;
            for (Hole hole : holes) {
                sum += hole.area();
            }
            return sum;
        }

        public boolean majorLeak() {
            for (Hole hole : holes) {
                if (hole.major()) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Openings known to lead into a huge space, by their lowest corner cell, with the game time they expire. */
    public static final class KnownHuge {
        private final Map<BlockPos, Long> expiry = new HashMap<>();

        boolean contains(BlockPos anchor, long now) {
            Long until = expiry.get(anchor);
            if (until == null) {
                return false;
            }
            if (until < now) {
                expiry.remove(anchor);
                return false;
            }
            return true;
        }

        void remember(BlockPos anchor, long now) {
            expiry.put(anchor.immutable(), now + ClimateBalance.KNOWN_HUGE_TTL_TICKS);
        }

        void forget(BlockPos anchor) {
            expiry.remove(anchor);
        }
    }

    private RoomScan() {
    }

    /** One bounded flood: its cells, the sky leak faces it found, the cells just below the floor, and what stopped it. */
    private static final class Flood {
        final Set<BlockPos> cells = new HashSet<>();
        /** Sky-seeing cells next to the room, with the way each was reached from the room (one entry per face). */
        final List<Map.Entry<BlockPos, Direction>> skyFaces = new ArrayList<>();
        /** Open cells right under the home floor, reached going down. */
        final Set<BlockPos> belowFloor = new HashSet<>();
        final Set<BlockPos> plugs = new HashSet<>();
        final Map<BlockPos, BlockState> sources = new HashMap<>();
        final Set<BlockPos> iceAndSnow = new HashSet<>();
        final List<BlockPos> water = new ArrayList<>();
        int visited;
        boolean overflow;
        /** Where the flood ran past its reach or into unloaded chunks, and where it stopped at the cap. */
        final List<Leak> edges = new ArrayList<>();
        /** {@link RoomScan#seesSky} answers this scan already has (a sky cell is met from several sides). */
        final Map<BlockPos, Boolean> sky = new HashMap<>();

        boolean seesSky(ServerLevel level, BlockPos pos) {
            Boolean known = sky.get(pos);
            if (known == null) {
                known = RoomScan.seesSky(level, pos);
                sky.put(pos.immutable(), known);
            }
            return known;
        }
        int unexplored;
    }

    /** @param indoorSource which blocks count as heat sources the room should note; null when no mod has any */
    public static Result scan(ServerLevel level, Collection<BlockPos> seeds, KnownHuge knownHuge,
                              @Nullable Predicate<BlockState> indoorSource) {
        return scan(level, seeds, Set.of(), knownHuge, indoorSource);
    }

    /**
     * @param closed seeds that are cells of the room but don't spread it (a venter's own block set into a ceiling:
     *               only its outlet cell spreads, so the space behind it stays out)
     */
    public static Result scan(ServerLevel level, Collection<BlockPos> seeds, Set<BlockPos> closed, KnownHuge knownHuge,
                              @Nullable Predicate<BlockState> indoorSource) {
        int cap = ClimateBalance.roomMaxBlocks();
        long now = level.getGameTime();
        int floorY = Integer.MAX_VALUE;
        for (BlockPos seed : seeds) {
            floorY = Math.min(floorY, floorBelow(level, seed));
        }

        Flood home = flood(level, seeds, seeds, floorY, Set.of(), closed, cap, indoorSource);
        List<Leak> leaks = new ArrayList<>();
        for (Map.Entry<BlockPos, Direction> face : home.skyFaces) {
            leaks.add(new Leak(face.getKey(), face.getValue(), Kind.SKY));
        }
        leaks.addAll(home.edges);
        Set<BlockPos> cells = new HashSet<>(home.cells);
        List<Hole> holes = new ArrayList<>(skyHoles(home.skyFaces));
        Set<BlockPos> plugs = new HashSet<>(home.plugs);
        Map<BlockPos, BlockState> sources = new HashMap<>(home.sources);
        Set<BlockPos> iceAndSnow = new HashSet<>(home.iceAndSnow);
        List<BlockPos> water = new ArrayList<>(home.water);
        int visited = home.visited;
        if (home.overflow) {
            holes.add(new Hole(Facing.SIDE, Math.min(home.unexplored, ClimateBalance.HUGE_SPACE_FACES_CAP), Kind.HUGE));
        }

        // Openings in the floor, biggest first: what's below each, a cellar or a cave?
        List<Set<BlockPos>> openings = groupFlat(home.belowFloor);
        openings.sort(Comparator.comparingInt(Set<BlockPos>::size).reversed());
        int budget = cap;
        for (Set<BlockPos> opening : openings) {
            if (cells.containsAll(opening)) {
                continue; // already reached from another opening's space
            }
            BlockPos anchor = lowestCorner(opening);
            if (budget <= 0 || knownHuge.contains(anchor, now)) {
                holes.add(new Hole(Facing.DOWN, opening.size(), Kind.HUGE));
                for (BlockPos c : opening) {
                    leaks.add(new Leak(c, Direction.DOWN, Kind.HUGE));
                }
                continue;
            }
            Flood below = flood(level, opening, seeds, Integer.MIN_VALUE, cells, Set.of(), Math.min(cap, budget), indoorSource);
            budget -= below.cells.size();
            visited += below.visited;
            if (below.overflow) {
                knownHuge.remember(anchor, now);
                holes.add(new Hole(Facing.DOWN, opening.size(), Kind.HUGE));
                for (BlockPos c : opening) {
                    leaks.add(new Leak(c, Direction.DOWN, Kind.HUGE));
                }
            } else {
                knownHuge.forget(anchor);
                cells.addAll(below.cells);
                holes.addAll(skyHoles(below.skyFaces));
                for (Map.Entry<BlockPos, Direction> face : below.skyFaces) {
                    leaks.add(new Leak(face.getKey(), face.getValue(), Kind.SKY));
                }
                plugs.addAll(below.plugs);
                sources.putAll(below.sources);
                iceAndSnow.addAll(below.iceAndSnow);
                water.addAll(below.water);
            }
        }
        return new Result(Set.copyOf(cells), List.copyOf(holes), List.copyOf(plugs), bounds(cells), visited,
                Map.copyOf(sources), List.copyOf(iceAndSnow), List.copyOf(water),
                List.copyOf(leaks.size() > MAX_LEAKS ? leaks.subList(0, MAX_LEAKS) : leaks));
    }

    /**
     * Breadth-first through open cells from {@code starts}, never into {@code exclude}, never below {@code floorY}
     * (cells just under it are only noted in {@link Flood#belowFloor}), within reach of {@code devices}, stopping at
     * {@code cap} cells.
     */
    private static Flood flood(ServerLevel level, Collection<BlockPos> starts, Collection<BlockPos> devices, int floorY,
                               Set<BlockPos> exclude, Set<BlockPos> closed, int cap, @Nullable Predicate<BlockState> indoorSource) {
        Flood flood = new Flood();
        Deque<BlockPos> frontier = new ArrayDeque<>();
        for (BlockPos start : starts) {
            BlockPos immutable = start.immutable();
            if (flood.cells.add(immutable) && !closed.contains(immutable)) {
                frontier.add(immutable); // a closed seed is a cell, but the room doesn't spread out of it
            }
        }
        while (!frontier.isEmpty()) {
            if (flood.cells.size() >= cap) {
                flood.overflow = true;
                flood.unexplored = frontier.size();
                for (BlockPos left : frontier) {
                    if (flood.edges.size() >= MAX_LEAKS) {
                        break;
                    }
                    flood.edges.add(new Leak(left, null, Kind.HUGE));
                }
                break;
            }
            BlockPos current = frontier.poll();
            for (Direction direction : Direction.values()) {
                BlockPos next = current.relative(direction);
                if (flood.cells.contains(next) || exclude.contains(next)) {
                    continue;
                }
                flood.visited++;
                if (!level.isLoaded(next)) {
                    // Unloaded: never read it (that would load the chunk); the room runs on past what can be seen.
                    flood.overflow = true;
                    flood.unexplored++;
                    if (flood.edges.size() < MAX_LEAKS) {
                        flood.edges.add(new Leak(next.immutable(), direction, Kind.HUGE));
                    }
                    continue;
                }
                BlockState state = level.getBlockState(next);
                // A wall is a wall wherever it stands: only open air past the reach means the room runs on. (Checking
                // the reach first counted every wall block at the edge of the reach, embedded panels too, as a leak.)
                if (!withinReach(next, devices) && !blocks(level, next, state, direction.getAxis())) {
                    flood.overflow = true;
                    flood.unexplored++;
                    if (flood.edges.size() < MAX_LEAKS) {
                        flood.edges.add(new Leak(next.immutable(), direction, Kind.HUGE));
                    }
                    continue;
                }
                if (!state.isAir()) {
                    if (state.is(Blocks.ICE) || RoomMelt.isSnow(state)) {
                        flood.iceAndSnow.add(next);
                    }
                    if (indoorSource != null && indoorSource.test(state)) {
                        flood.sources.put(next, state);
                    }
                }
                if (blocks(level, next, state, direction.getAxis())) {
                    if (ClimatePlugs.isOpenable(state)) {
                        flood.plugs.add(next.immutable());
                    }
                    continue;
                }
                if (flood.seesSky(level, next)) {
                    flood.skyFaces.add(Map.entry(next.immutable(), direction));
                    continue;
                }
                if (next.getY() < floorY) {
                    flood.belowFloor.add(next.immutable());
                    continue;
                }
                FluidState fluid = state.getFluidState();
                if (fluid.isSource() && fluid.is(FluidTags.WATER)) {
                    flood.water.add(next);
                }
                flood.cells.add(next);
                frontier.add(next);
            }
        }
        return flood;
    }

    /** Groups sky leak faces into holes: touching sky cells reached the same way make one hole of their face count. */
    private static List<Hole> skyHoles(List<Map.Entry<BlockPos, Direction>> faces) {
        Map<Facing, Map<BlockPos, Integer>> byFacing = new EnumMap<>(Facing.class);
        for (Map.Entry<BlockPos, Direction> face : faces) {
            Facing facing = face.getValue() == Direction.UP ? Facing.UP
                    : face.getValue() == Direction.DOWN ? Facing.DOWN : Facing.SIDE;
            byFacing.computeIfAbsent(facing, f -> new HashMap<>()).merge(face.getKey(), 1, Integer::sum);
        }
        List<Hole> holes = new ArrayList<>();
        for (Map.Entry<Facing, Map<BlockPos, Integer>> entry : byFacing.entrySet()) {
            Map<BlockPos, Integer> faceCount = entry.getValue();
            Set<BlockPos> seen = new HashSet<>();
            for (BlockPos start : faceCount.keySet()) {
                if (!seen.add(start)) {
                    continue;
                }
                int area = 0;
                Deque<BlockPos> queue = new ArrayDeque<>();
                queue.add(start);
                while (!queue.isEmpty()) {
                    BlockPos pos = queue.poll();
                    area += faceCount.get(pos);
                    for (Direction d : Direction.values()) {
                        BlockPos n = pos.relative(d);
                        if (faceCount.containsKey(n) && seen.add(n)) {
                            queue.add(n);
                        }
                    }
                }
                holes.add(new Hole(entry.getKey(), area, Kind.SKY));
            }
        }
        return holes;
    }

    /** Groups cells into openings: touching cells on the same layer (a hole in a floor). */
    private static List<Set<BlockPos>> groupFlat(Set<BlockPos> cells) {
        List<Set<BlockPos>> groups = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos start : cells) {
            if (!seen.add(start)) {
                continue;
            }
            Set<BlockPos> group = new HashSet<>();
            Deque<BlockPos> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                BlockPos pos = queue.poll();
                group.add(pos);
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos n = pos.relative(d);
                    if (cells.contains(n) && seen.add(n)) {
                        queue.add(n);
                    }
                }
            }
            groups.add(group);
        }
        return groups;
    }

    private static BlockPos lowestCorner(Set<BlockPos> cells) {
        BlockPos best = null;
        for (BlockPos pos : cells) {
            if (best == null || pos.getY() < best.getY() || (pos.getY() == best.getY()
                    && (pos.getX() < best.getX() || (pos.getX() == best.getX() && pos.getZ() < best.getZ())))) {
                best = pos;
            }
        }
        return best;
    }

    /** The lowest Y reachable by dropping straight down from {@code seed} through open cells (the seed's own Y if none). */
    private static int floorBelow(ServerLevel level, BlockPos seed) {
        int y = seed.getY();
        BlockPos.MutableBlockPos cursor = seed.mutable();
        for (int i = 0; i < ClimateBalance.ROOM_MAX_RANGE; i++) {
            cursor.move(Direction.DOWN);
            if (!level.isLoaded(cursor)) {
                break;
            }
            BlockState state = level.getBlockState(cursor);
            if (blocks(level, cursor, state, Direction.Axis.Y) || seesSky(level, cursor)) {
                break;
            }
            y = cursor.getY();
        }
        return y;
    }

    /**
     * Whether air at {@code pos} is open to the sky: nothing above it stops air moving up (a roof, a ceiling, a closed
     * or open trapdoor, glass, leaves: whatever {@link #blocks} calls a wall on the vertical axis). Sky light can't
     * tell this: it shines straight through glass, trapdoors and leaves, so a room under a glass roof or a closed hatch
     * used to read as outdoors. Walks up only to the column's highest block (above that is open air).
     */
    public static boolean seesSky(net.minecraft.world.level.Level level, BlockPos pos) {
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        if (pos.getY() >= top) {
            return true;
        }
        BlockPos.MutableBlockPos cursor = pos.mutable();
        for (int y = pos.getY() + 1; y < top; y++) {
            cursor.setY(y);
            BlockState state = level.getBlockState(cursor);
            if (!state.isAir() && blocks(level, cursor, state, Direction.Axis.Y)) {
                return false;
            }
        }
        return true;
    }

    private static boolean withinReach(BlockPos pos, Collection<BlockPos> seeds) {
        for (BlockPos seed : seeds) {
            int d = Math.max(Math.abs(pos.getX() - seed.getX()),
                    Math.max(Math.abs(pos.getY() - seed.getY()), Math.abs(pos.getZ() - seed.getZ())));
            if (d <= ClimateBalance.ROOM_MAX_RANGE) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether air moving along {@code axis} is stopped by the block at {@code pos}: a {@link ClimatePlugs} plug, or a
     * collision shape covering the whole cross-section across that axis (sampled on a 4x4 grid, so stairs, doors and
     * panes all read right).
     */
    public static boolean blocks(BlockGetter level, BlockPos pos, BlockState state, Direction.Axis axis) {
        if (state.isAir()) {
            return false;
        }
        if (ClimatePlugs.isOpenable(state) || ClimatePlugs.seals(state)) {
            // A door, trapdoor or gate is always the edge of a space, open or shut (its door link carries the air).
            return true;
        }
        if (state.is(BARRIER)) {
            return true;
        }
        if (state.is(PASSABLE)) {
            return false;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return false;
        }
        List<AABB> boxes = shape.toAabbs();
        for (double u : SAMPLES) {
            for (double v : SAMPLES) {
                if (!covered(boxes, axis, u, v)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean covered(List<AABB> boxes, Direction.Axis axis, double u, double v) {
        for (AABB box : boxes) {
            boolean hit = switch (axis) {
                case X -> box.minY <= u && u <= box.maxY && box.minZ <= v && v <= box.maxZ;
                case Y -> box.minX <= u && u <= box.maxX && box.minZ <= v && v <= box.maxZ;
                case Z -> box.minX <= u && u <= box.maxX && box.minY <= v && v <= box.maxY;
            };
            if (hit) {
                return true;
            }
        }
        return false;
    }

    private static AABB bounds(Set<BlockPos> cells) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : cells) {
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        return new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
    }
}
