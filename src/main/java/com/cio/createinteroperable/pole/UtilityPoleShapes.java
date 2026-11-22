package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.ShapeRotation.Box;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Outline shapes of a Utility Pole block and its extended arm, built from the
 * same parts as the model (boxes in 1/16 voxels, in the frame each part is
 * drawn in, turned like the model). Collision stays the fence post's.
 * Assembled shapes are cached by what they're made of.
 */
public final class UtilityPoleShapes {
    private static final VoxelShape POST = Block.box(6, 0, 6, 10, 16, 10);
    /**
     * The hollow BASE, its junction box opening south: the pole's walls around
     * the hollow, the base plate, the rail, the casing round the opening, and,
     * inside, the nubs and the fuse (so a click can reach them with the door
     * open). The lever and the door are added by state.
     */
    private static final Map<Direction, VoxelShape> BASE = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(6, 1, 6, 7, 16, 10), new Box(9, 1, 6, 10, 16, 10), new Box(7, 1, 6, 9, 16, 7),
            new Box(7, 14, 9, 9, 16, 10), new Box(7, 1, 9, 9, 3, 10), new Box(5, 0, 5, 11, 1, 11),
            new Box(7, 1, 7, 9, 16, 8), new Box(7, 7, 8, 9, 9, 9),
            new Box(6, 3, 10, 7, 14, 11), new Box(9, 3, 10, 10, 14, 11), new Box(6, 2, 10, 10, 3, 11), new Box(6, 14, 10, 10, 15, 11),
            new Box(6.8, 3, 8, 7.8, 4, 9), new Box(8.2, 3, 8, 9.2, 4, 9), new Box(6.8, 6, 8, 7.8, 7, 9), new Box(8.2, 6, 8, 9.2, 7, 9),
            new Box(6.8, 9, 8, 7.8, 10, 9), new Box(8.2, 9, 8, 9.2, 10, 9), new Box(6.8, 13, 8, 7.8, 14, 9), new Box(8.2, 13, 8, 9.2, 14, 9));
    /** The power lever (tilted, so roughly), on and off: off sits a pixel lower. */
    private static final Map<Direction, VoxelShape> BASE_LEVER_ON = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 7.6, 8.4, 9, 9.6, 10));
    private static final Map<Direction, VoxelShape> BASE_LEVER_OFF = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 6.6, 8.4, 9, 8.6, 10));
    /** The closed door over the whole opening, and the open one swung out round its hinge (its bounds). */
    private static final Map<Direction, VoxelShape> BASE_DOOR_CLOSED = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(6, 2, 10, 10, 15, 11.1));
    private static final Map<Direction, VoxelShape> BASE_DOOR_OPEN = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(10, 2, 11.1, 12, 15, 14.6));
    /** A built-in wire riser section's tube and cap (its head pins are clicked as wire nodes). */
    private static final Map<Direction, VoxelShape> RISER = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(6.5, 0, 11.5, 9.5, 16, 14.5));
    /** The riser's pin cubes by section (foot pins and/or head pins), so the tight PG terminal boxes have a surface to hit. */
    private static final Map<UtilityPoleRisers.Section, Map<Direction, VoxelShape>> RISER_PINS =
            new java.util.EnumMap<>(UtilityPoleRisers.Section.class);
    private static final VoxelShape BANDS = Shapes.or(Block.box(5, 14, 5, 11, 15, 11), Block.box(5, 1, 5, 11, 2, 11));
    private static final Map<Direction, VoxelShape> CONNECTOR_MOUNT = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 1, 11, 9, 15, 12));
    private static final List<Map<Direction, VoxelShape>> CONNECTOR_PINS = new ArrayList<>();
    /** The bracket a device hangs on: upright, its two arms and the four holder slats. */
    private static final Map<Direction, VoxelShape> BLOCK_MOUNT = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 1, 15, 9, 15, 16), new Box(7, 14, 11, 9, 15, 15), new Box(7, 1, 11, 9, 2, 15),
            new Box(4, 2, 15.5, 12, 4, 16), new Box(4, 5, 15.5, 12, 7, 16),
            new Box(4, 8, 15.5, 12, 10, 16), new Box(4, 11, 15.5, 12, 13, 16));
    /**
     * The transformer bracket's two uprights and top arm. Its shelf and lower arm sit
     * below this block and under the device: drawn, not part of the shape.
     */
    private static final Map<Direction, VoxelShape> TRANSFORMER_MOUNT = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 0, 11, 9, 16, 12), new Box(7, 0, 15, 9, 16, 16), new Box(7, 15, 12, 9, 16, 15));
    private static final VoxelShape TRANSFORMER_BANDS = Shapes.or(Block.box(5, 3, 5, 11, 4, 11), Block.box(5, 12, 5, 11, 13, 11));
    /**
     * A street sign: its hinge and the part of its plate inside this block (the rest
     * reaches into the next space, drawn only), and the two bands it hangs from.
     */
    private static final Map<Direction, VoxelShape> STREET_SIGN = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7.5, 1.5, 10.5, 8.5, 3.5, 11.5), new Box(7.75, 0.5, 11.5, 8.25, 4.5, 16));
    private static final VoxelShape STREET_SIGN_BANDS = Shapes.or(Block.box(5, 1, 5, 11, 2, 11), Block.box(5, 3, 5, 11, 4, 11));
    /** The plate a fixture hangs on, its two arms, and the bands they hang from. */
    private static final Map<Direction, VoxelShape> FIXTURE_MOUNT = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(4, 4, 15, 12, 12, 16), new Box(7, 10, 11, 9, 11, 15), new Box(7, 5, 11, 9, 6, 15));
    /** The bands holding a pole-style Streetlight's arms (y 0.9-1.9): just below and above them. */
    private static final VoxelShape STREETLIGHT_BANDS = Shapes.or(Block.box(5, 0, 5, 11, 0.9, 11), Block.box(5, 1.9, 5, 11, 2.9, 11));
    private static final VoxelShape FIXTURE_BANDS = Shapes.or(Block.box(5, 5, 5, 11, 6, 11), Block.box(5, 10, 5, 11, 11, 11));
    /** The high arm a factory light hangs from, its brace, and its bands. */
    private static final Map<Direction, VoxelShape> FACTORY_LIGHT_MOUNT = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 13, 10, 9, 15, 16), new Box(7, 12, 10, 9, 13, 14));
    private static final VoxelShape FACTORY_LIGHT_BANDS = Shapes.or(Block.box(5, 12, 5, 11, 13, 11), Block.box(5, 14, 5, 11, 15, 11));
    /** Short cross-arm pointing east with its pin. */
    private static final Map<Direction, VoxelShape> POLE_MOUNT = ShapeRotation.forHorizontalFacing(Direction.EAST,
            new Box(10, 10, 7, 16, 12, 9), new Box(13, 12, 7, 15, 15, 9));
    private static final Map<Direction, VoxelShape> EXTENDED_ARM = ShapeRotation.forHorizontalFacing(Direction.EAST,
            new Box(0, 10, 7, 14, 12, 9));
    private static final List<Map<Direction, VoxelShape>> EXTENDED_ARM_PINS = new ArrayList<>();
    /** A component stand-off's collar (y 7-9) and its arm out to the plate; the plate is per element ({@link #componentPlate}). */
    private static final VoxelShape COMPONENT_BANDS = Block.box(5, 7, 5, 11, 9, 11);
    private static final Map<Direction, VoxelShape> COMPONENT_ARM = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            new Box(7, 7, 11, 9, 9, 15));
    private static final Map<UtilityPoleMounts.ComponentPlate, Map<Direction, VoxelShape>> COMPONENT_PLATES =
            new java.util.EnumMap<>(UtilityPoleMounts.ComponentPlate.class);
    private static final Map<Long, VoxelShape> CACHE = new ConcurrentHashMap<>();
    /** Pole shapes by everything but the brackets, and the packed brackets ({@link UtilityPoleMounts}) on their own. */
    private record PoleKey(long bits, long mounts) {
    }

    private static final Map<PoleKey, VoxelShape> POLE_CACHE = new ConcurrentHashMap<>();


    static {
        for (UtilityPoleMounts.ComponentPlate plate : UtilityPoleMounts.ComponentPlate.values()) {
            COMPONENT_PLATES.put(plate, ShapeRotation.forHorizontalFacing(Direction.SOUTH,
                    new Box(plate.x0, plate.y0, 15, plate.x1, plate.y1, 16)));
        }
        for (double y : new double[]{14, 11, 8, 5, 2}) {
            CONNECTOR_PINS.add(ShapeRotation.forHorizontalFacing(Direction.SOUTH, new Box(7, y - 1, 12, 9, y + 1, 15)));
        }
        for (double x : new double[]{2, 6, 10}) {
            EXTENDED_ARM_PINS.add(ShapeRotation.forHorizontalFacing(Direction.EAST, new Box(x - 1, 12, 7, x + 1, 15, 9)));
        }
    }

    static {
        for (UtilityPoleRisers.Section section : UtilityPoleRisers.Section.values()) {
            if (section.foot || section.head) {
                RISER_PINS.put(section, ShapeRotation.forHorizontalFacing(Direction.SOUTH, UtilityPoleRisers.cubes(section).stream()
                        .map(c -> new Box(c[0], c[1], c[2], c[3], c[4], c[5])).toArray(Box[]::new)));
            }
        }
    }

    private UtilityPoleShapes() {
    }

    /**
     * @param mounts the brackets showing (see {@link UtilityPoleBlock#visibleMounts})
     * @param signs  the sides holding a street sign ({@link UtilityPoleSigns#sides})
     * @param risers every riser side's section ({@link UtilityPoleRisers#packed})
     */
    public static VoxelShape pole(BlockState state, UtilityPoleLayout layout, long mounts, int signs, int risers) {
        UtilityPoleSegment segment = state.getValue(UtilityPoleBlock.SEGMENT);
        Direction facing = state.getValue(UtilityPoleBlock.FACING);
        boolean open = state.getValue(UtilityPoleBlock.OPEN), lever = state.getValue(UtilityPoleBlock.LEVER);
        long bits = segment.ordinal() | facing.get2DDataValue() << 2 | layout.poleMounts() << 4
                | (long) layout.connectorPins() << 8 | (open ? 1L : 0) << 28 | (lever ? 1L : 0) << 29 | (long) signs << 30
                | (long) risers << 34;
        return POLE_CACHE.computeIfAbsent(new PoleKey(bits, mounts), k -> assemble(segment, facing, layout, mounts, open, lever, signs, risers));
    }

    private static VoxelShape assemble(UtilityPoleSegment segment, Direction facing, UtilityPoleLayout layout, long mounts,
                                       boolean open, boolean lever, int signs, int risers) {
        VoxelShape shape = POST;
        switch (segment) {
            case BASE -> shape = Shapes.or(BASE.get(facing), (lever ? BASE_LEVER_ON : BASE_LEVER_OFF).get(facing),
                    (open ? BASE_DOOR_OPEN : BASE_DOOR_CLOSED).get(facing));
            case MID -> {
                int transformers = UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.TRANSFORMER);
                if (layout.hasConnectorMounts() || UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.BLOCK) != 0 || transformers != 0) {
                    shape = Shapes.or(shape, BANDS);
                }
                if (transformers != 0) {
                    shape = Shapes.or(shape, TRANSFORMER_BANDS);
                }
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (layout.hasConnectorMount(side)) {
                        shape = Shapes.or(shape, CONNECTOR_MOUNT.get(side));
                        for (int pin = 0; pin < UtilityPoleLayout.MAX_CONNECTOR_PINS; pin++) {
                            if (layout.hasConnectorPin(side, pin)) {
                                shape = Shapes.or(shape, CONNECTOR_PINS.get(pin).get(side));
                            }
                        }
                    } else if (UtilityPoleMounts.has(mounts, UtilityPoleMounts.Kind.BLOCK, side)) {
                        shape = Shapes.or(shape, BLOCK_MOUNT.get(side));
                    } else if (UtilityPoleMounts.has(mounts, UtilityPoleMounts.Kind.TRANSFORMER, side)) {
                        shape = Shapes.or(shape, TRANSFORMER_MOUNT.get(side));
                    }
                }
            }
            case TOP -> {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (layout.hasPoleMount(side)) {
                        shape = Shapes.or(shape, POLE_MOUNT.get(side));
                    }
                }
            }
        }
        if (segment != UtilityPoleSegment.BASE && signs != 0) {
            shape = Shapes.or(shape, STREET_SIGN_BANDS);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if ((signs & UtilityPoleLayout.bit(side)) != 0) {
                    shape = Shapes.or(shape, STREET_SIGN.get(side));
                }
            }
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            UtilityPoleRisers.Section section = UtilityPoleRisers.unpack(risers, side);
            if (section != null) {
                shape = Shapes.or(shape, RISER.get(side));
                Map<Direction, VoxelShape> pins = RISER_PINS.get(section);
                if (pins != null) {
                    shape = Shapes.or(shape, pins.get(side));
                }
            }
        }
        return Shapes.or(shape, hangers(mounts)).optimize();
    }

    /** The fixture and factory light brackets and component stand-offs, which a MID and a TOP both carry. */
    private static VoxelShape hangers(long mounts) {
        VoxelShape shape = Shapes.empty();
        int fixtures = UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.FIXTURE);
        int lights = UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.FACTORY_LIGHT);
        if (fixtures != 0) {
            shape = Shapes.or(shape, FIXTURE_BANDS);
        }
        if (UtilityPoleMounts.sides(mounts, UtilityPoleMounts.Kind.STREETLIGHT) != 0) {
            shape = Shapes.or(shape, STREETLIGHT_BANDS);
        }
        if (lights != 0) {
            shape = Shapes.or(shape, FACTORY_LIGHT_BANDS);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if ((fixtures & UtilityPoleLayout.bit(side)) != 0) {
                shape = Shapes.or(shape, FIXTURE_MOUNT.get(side));
            }
            if ((lights & UtilityPoleLayout.bit(side)) != 0) {
                shape = Shapes.or(shape, FACTORY_LIGHT_MOUNT.get(side));
            }
            UtilityPoleMounts.ComponentPlate plate = UtilityPoleMounts.plate(mounts, side);
            if (plate != null && UtilityPoleMounts.has(mounts, UtilityPoleMounts.Kind.COMPONENT, side)) {
                shape = Shapes.or(shape, COMPONENT_BANDS, COMPONENT_ARM.get(side), COMPONENT_PLATES.get(plate).get(side));
            }
        }
        return shape;
    }

    /** An extended arm: the arm itself and however many pins it carries. */
    public static VoxelShape arm(Direction facing, int pins) {
        return CACHE.computeIfAbsent(-1L - (facing.get2DDataValue() | pins << 2), k -> {
            VoxelShape shape = EXTENDED_ARM.get(facing);
            for (int pin = 0; pin < pins; pin++) {
                shape = Shapes.or(shape, EXTENDED_ARM_PINS.get(pin).get(facing));
            }
            return shape.optimize();
        });
    }
}
