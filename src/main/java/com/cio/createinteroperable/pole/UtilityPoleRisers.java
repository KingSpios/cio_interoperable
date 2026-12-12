package com.cio.createinteroperable.pole;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The built-in wire riser: a slim tube on a side of the Utility Pole itself, put on
 * with a Hopper (both grids' poles), one section per pole block. Stacked
 * sections on the same side of one column make one riser: the lowest is its
 * {@link Section#BASE}, with five foot pins at the bottom (L1, L2, L3, N, T), the highest
 * its {@link Section#TOP}, with five head pins, and any between are {@link Section#MIDDLE}s.
 * A lone section is both ({@link Section#LONE}). Each foot pin is bridged to the head pin
 * with the same name (L1 to L1, and so on), see {@code CeeUtilityPoleDevice} and
 * {@code CpgUtilityPoleBlockEntity}.
 *
 * <p>Which section a block is comes from the poles above and below, never stored.
 * Parts {@code utility_pole/riser_foot|tube|head}, cut from the artist's
 * {@code new_utility_pole_riser_part_*.json}, drawn on the south side. The foot pins
 * reach 0.3 px below the block, on purpose: they show where to wire.</p>
 *
 * <p>Node ids {@code 300 + 10 * side + pin}: pins 0-4 the foot's, 5-9 the head's, in
 * {@link #PIN_NAMES} order.</p>
 */
public final class UtilityPoleRisers {
    public static final int PINS = 5;
    public static final String[] PIN_NAMES = {"L1", "L2", "L3", "N", "T"};
    /** The longest riser a base looks up for its top. */
    public static final int MAX_RUN = 64;
    private static final int FIRST_ID = 300;

    public enum Section {
        LONE(true, true), BASE(true, false), MIDDLE(false, false), TOP(false, true);

        public final boolean foot, head;

        Section(boolean foot, boolean head) {
            this.foot = foot;
            this.head = head;
        }
    }

    private static final Section[] SECTIONS = Section.values();

    // Pin centres in pixels, drawn south (from the artist's models): foot pins at the bottom,
    // head pins on the cap; the rotated head pins' centres are turned the way their elements are.
    // Both rows run the same way across the tube (L1 at high x, L2 in the middle and outermost,
    // L3 at low x, then N at high x and T at low x on the inner row), so a pin sits over its namesake.
    private static final double[][] FOOT = {{9.2, 0.2, 13.7}, {8, 0.2, 14.2}, {6.8, 0.2, 13.7}, {8.8, 0.2, 12.3}, {7.2, 0.2, 12.3}};
    private static final double[][] HEAD = {{10.73, 15, 14.15}, {8, 15, 15.6}, {5.07, 15, 14.15}, {9.48, 15, 11.47}, {6.52, 15, 11.47}};
    private static final Vec3[][] FOOT_AT = new Vec3[4][PINS];
    private static final Vec3[][] HEAD_AT = new Vec3[4][PINS];
    /**
     * Half the footprint (px) of each pin cube, drawn south: the foot pins are 1 px cubes, the
     * head pins 2 px cubes turned 22.5 (L1, L3), 0 (L2) or 45 degrees (N, T) about y, so their
     * bounds are 2 * (cos + sin) across. Heights: foot cubes y -0.3..0.7, head cubes y 14..16.
     */
    private static final double[] FOOT_HALF = {0.5, 0.5, 0.5, 0.5, 0.5};
    private static final double[] HEAD_HALF = {1.31, 1, 1.31, 1.42, 1.42};
    private static final double FOOT_Y1 = -0.3, FOOT_Y2 = 0.7, HEAD_Y1 = 14, HEAD_Y2 = 16;
    /**
     * Power Grid's terminal boxes (block units), drawn south and turned like the pins: each pin
     * cube's bounds plus {@link #CHECK_MARGIN}, because PG's check treats the max bound as
     * exclusive and a hit lands exactly on the cube's face (the cubes themselves are in the
     * block's shape, {@link #cubes}).
     */
    private static final double CHECK_MARGIN = 0.1;
    private static final AABB[][] FOOT_BOX = new AABB[4][PINS];
    private static final AABB[][] HEAD_BOX = new AABB[4][PINS];
    /** Every riser node id, side by side (pins 0-9 of side 0, then side 1, ...): Power Grid's fixed terminal order. */
    public static final int[] IDS = new int[4 * 2 * PINS];

    static {
        for (int i = 0; i < IDS.length; i++) {
            IDS[i] = FIRST_ID + 10 * (i / (2 * PINS)) + i % (2 * PINS);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int pin = 0; pin < PINS; pin++) {
                FOOT_AT[side.get2DDataValue()][pin] = UtilityPoleNodes.turn(px(FOOT[pin]), Direction.SOUTH, side);
                HEAD_AT[side.get2DDataValue()][pin] = UtilityPoleNodes.turn(px(HEAD[pin]), Direction.SOUTH, side);
                FOOT_BOX[side.get2DDataValue()][pin] = turnBox(FOOT[pin], FOOT_HALF[pin] + CHECK_MARGIN,
                        FOOT_Y1 - CHECK_MARGIN, FOOT_Y2 + CHECK_MARGIN, side);
                HEAD_BOX[side.get2DDataValue()][pin] = turnBox(HEAD[pin], HEAD_HALF[pin] + CHECK_MARGIN,
                        HEAD_Y1 - CHECK_MARGIN, HEAD_Y2 + CHECK_MARGIN, side);
            }
        }
    }

    private UtilityPoleRisers() {
    }

    /**
     * The pin cubes of one section (px, drawn south; clamped into the block), as
     * {x1, y1, z1, x2, y2, z2} rows: the foot's pins and/or the head's, as the section has them.
     */
    public static List<double[]> cubes(Section section) {
        List<double[]> cubes = new ArrayList<>();
        for (int pin = 0; pin < PINS; pin++) {
            if (section.foot) {
                cubes.add(cube(FOOT[pin], FOOT_HALF[pin], FOOT_Y1, FOOT_Y2));
            }
            if (section.head) {
                cubes.add(cube(HEAD[pin], HEAD_HALF[pin], HEAD_Y1, HEAD_Y2));
            }
        }
        return cubes;
    }

    /**
     * Where a cube past the block's edge is cut (px): short of 16, so its outer face stays inside
     * the terminal box (clamped to 16, whose max bound PG treats as exclusive).
     */
    private static final double EDGE = 15.9;

    private static double[] cube(double[] centre, double half, double y1, double y2) {
        return new double[]{Math.max(0, centre[0] - half), Math.max(0, y1), Math.max(0, centre[2] - half),
                Math.min(EDGE, centre[0] + half), Math.min(16, y2), Math.min(EDGE, centre[2] + half)};
    }

    private static AABB turnBox(double[] centre, double half, double y1, double y2, Direction side) {
        double dx = half, dz = half;
        // Kept inside the block across (head pin L2's cube reaches past the block's edge).
        Vec3 a = UtilityPoleNodes.turn(new Vec3(Math.max(0, centre[0] - dx) / 16, y1 / 16, Math.max(0, centre[2] - dz) / 16), Direction.SOUTH, side);
        Vec3 b = UtilityPoleNodes.turn(new Vec3(Math.min(16, centre[0] + dx) / 16, y2 / 16, Math.min(16, centre[2] + dz) / 16), Direction.SOUTH, side);
        return new AABB(a, b);
    }

    private static Vec3 px(double[] p) {
        return new Vec3(p[0] / 16, p[1] / 16, p[2] / 16);
    }

    public static int foot(Direction side, int pin) {
        return FIRST_ID + 10 * side.get2DDataValue() + pin;
    }

    public static int head(Direction side, int pin) {
        return foot(side, PINS + pin);
    }

    public static boolean isRiserNode(int id) {
        return id >= FIRST_ID && id < FIRST_ID + 40 && (id - FIRST_ID) % 10 < 2 * PINS;
    }

    public static boolean isHead(int id) {
        return (id - FIRST_ID) % 10 >= PINS;
    }

    /** The pin's name (L1, L2, L3, N, T). */
    public static String pinName(int id) {
        return PIN_NAMES[(id - FIRST_ID) % 10 % PINS];
    }

    private static boolean hasRiser(BlockGetter level, BlockPos pos, Direction side) {
        return loadedBlockEntity(level, pos) instanceof UtilityPoleFittings pole && pole.layout().hasRiser(side);
    }

    /**
     * The block entity at {@code pos} only if its chunk is already loaded; never loads one. Every riser
     * neighbour read goes through here: they run from {@code getShape}, from Power Grid's terminal
     * lookups and from a pole's unload ({@code invalidate}), and a plain {@code getBlockState} /
     * {@code getBlockEntity} there re-loads a chunk that is unloading, which hung world saves at
     * "waiting for N chunks to unload" (0.1.399-0.1.402, once {@code getShape} read the risers).
     * Off the server thread {@code getChunkNow} is null too, so other mods' threads never wait on it.
     */
    @Nullable
    public static BlockEntity loadedBlockEntity(BlockGetter level, BlockPos pos) {
        if (level instanceof Level world) {
            if (world.isOutsideBuildHeight(pos)) {
                return null;
            }
            LevelChunk chunk = world.getChunkSource().getChunkNow(
                    SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
            return chunk == null ? null : chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
        }
        return level.getBlockEntity(pos);
    }

    /** The section of the riser on the pole at {@code pos}'s {@code side}, or null when that side has none. */
    @Nullable
    public static Section section(BlockGetter level, BlockPos pos, UtilityPoleLayout layout, Direction side) {
        if (!layout.hasRiser(side)) {
            return null;
        }
        boolean below = hasRiser(level, pos.below(), side), above = hasRiser(level, pos.above(), side);
        return below ? (above ? Section.MIDDLE : Section.TOP) : (above ? Section.BASE : Section.LONE);
    }

    /** Every side's section, 3 bits a side (0 none, else ordinal + 1), for model and cache keys. */
    public static int packed(BlockGetter level, BlockPos pos, UtilityPoleLayout layout) {
        if (!layout.hasRisers()) {
            return 0;
        }
        int packed = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Section section = section(level, pos, layout, side);
            if (section != null) {
                packed |= (section.ordinal() + 1) << (3 * side.get2DDataValue());
            }
        }
        return packed;
    }

    @Nullable
    public static Section unpack(int packed, Direction side) {
        int code = packed >> (3 * side.get2DDataValue()) & 7;
        return code == 0 ? null : SECTIONS[code - 1];
    }

    /** The topmost section above (or at) a base at {@code base} on {@code side}. */
    public static BlockPos top(BlockGetter level, BlockPos base, Direction side) {
        BlockPos top = base;
        for (int i = 0; i < MAX_RUN && hasRiser(level, top.above(), side); i++) {
            top = top.above();
        }
        return top;
    }

    /** The riser pins this pole block has: foot pins on a base, head pins on a top. */
    public static Map<Integer, Vec3> nodes(BlockGetter level, BlockPos pos, UtilityPoleLayout layout) {
        Map<Integer, Vec3> nodes = new LinkedHashMap<>();
        if (!layout.hasRisers()) {
            return nodes;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Section section = section(level, pos, layout, side);
            if (section == null) {
                continue;
            }
            for (int pin = 0; pin < PINS; pin++) {
                if (section.foot) {
                    nodes.put(foot(side, pin), FOOT_AT[side.get2DDataValue()][pin]);
                }
                if (section.head) {
                    nodes.put(head(side, pin), HEAD_AT[side.get2DDataValue()][pin]);
                }
            }
        }
        return nodes;
    }

    /** The riser pin {@code id}, or null when this pole block doesn't have it. */
    @Nullable
    public static Vec3 node(BlockGetter level, BlockPos pos, UtilityPoleLayout layout, int id) {
        if (!isRiserNode(id)) {
            return null;
        }
        Direction side = Direction.from2DDataValue((id - FIRST_ID) / 10);
        Section section = section(level, pos, layout, side);
        int pin = (id - FIRST_ID) % 10;
        if (section == null || (isHead(id) ? !section.head : !section.foot)) {
            return null;
        }
        return isHead(id) ? HEAD_AT[side.get2DDataValue()][pin - PINS] : FOOT_AT[side.get2DDataValue()][pin];
    }

    /** Power Grid's click box (block units) of riser pin {@code id}, whichever section the block is. */
    public static AABB box(int id) {
        int side = (id - FIRST_ID) / 10, pin = (id - FIRST_ID) % 10;
        return isHead(id) ? HEAD_BOX[side][pin - PINS] : FOOT_BOX[side][pin];
    }

    /** Where riser pin {@code id} stands (block units), whichever section the block is. */
    public static Vec3 at(int id) {
        int side = (id - FIRST_ID) / 10, pin = (id - FIRST_ID) % 10;
        return isHead(id) ? HEAD_AT[side][pin - PINS] : FOOT_AT[side][pin];
    }
}
