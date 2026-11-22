package com.cio.createinteroperable.trafficsignal.cee;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared facts of the CEE Traffic Signal: a two-block signal head (the Land of Signals
 * "Trafficsley" model by KingSpios, cut at y = 16 px by
 * {@code z_working_assets/traffic_signal/make_traffic_signal.py}). The player places the
 * {@link TrafficSignalBlock lower block}, which owns the junction box, the pins, the device and
 * the block entity; it puts the {@link TrafficSignalTopBlock upper block} above itself.
 *
 * <p>Model coordinates are the south-facing model's: lamps face south (+z), the junction box's
 * back sits on the north face (z = 0), where a Utility Pole's tall bracket holds it. The model is
 * turned by {@link #yaw}: the facing's quarter turn ({@link #angleFor}, as the blockstate's
 * {@code y}) plus the wrench's {@link Turn} of &plusmn;45&deg; (baked into the generated models).
 * Everything turns about the block's centre, so nothing leaves the block.</p>
 *
 * <p>Lamps: red on top (upper block), yellow in the middle (across the cut), green at the bottom.
 * The {@code red}/{@code yellow}/{@code green} properties are the lamps actually lit.</p>
 */
public final class TrafficSignal {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty RED = BooleanProperty.create("red");
    public static final BooleanProperty YELLOW = BooleanProperty.create("yellow");
    public static final BooleanProperty GREEN = BooleanProperty.create("green");
    /** Lit lamps are browning out (supply between the brownout and full voltages): no emissive lens, dimmer glow. */
    public static final BooleanProperty DIM = BooleanProperty.create("dim");
    /** The wrench's one-time 45 degree turn either way from {@link #FACING}. */
    public static final EnumProperty<Turn> TURN = EnumProperty.create("turn", Turn.class);

    /**
     * A diagonal turn. {@link #degrees} is in the blockstate {@code y} sense (positive turns a
     * south-facing head towards west), added to the facing's quarter turn.
     */
    public enum Turn implements StringRepresentable {
        LEFT(-45), STRAIGHT(0), RIGHT(45);

        public final int degrees;

        Turn(int degrees) {
            this.degrees = degrees;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Lamp bits, as the device and the block entity pass them around. */
    public static final int RED_BIT = 1, YELLOW_BIT = 2, GREEN_BIT = 4;
    public static final int[] LAMP_BITS = {RED_BIT, YELLOW_BIT, GREEN_BIT};

    /** Node ids: supply + / - on the junction box's sides, the data pin (Peripheral Cable) set into the box's back. */
    public static final int POSITIVE = 0, NEGATIVE = 1, DATA = 2;

    static final Vec3 POSITIVE_POS = px(4.5, 3.5, 1.5);
    static final Vec3 NEGATIVE_POS = px(11.5, 3.5, 1.5);
    /** The data pin sits inside the junction box, its end 0.1 px proud of the box's back (the block's north face). */
    static final Vec3 DATA_POS = px(8.0, 8.0, 0.0);

    /** The lamps' light, per block half, while one of its lamps is lit. */
    public static final int LIGHT = 7;
    /** The light of a half whose lit lamps are browning out. */
    public static final int DIM_LIGHT = 4;

    private static final AABB[] LOWER_BOXES = {
            box(5, 0, 0, 11, 16, 3),            // junction box + pole
            box(2, 1, 3, 14, 16, 3.5),          // back plate
            box(4.7, 6, 3.2, 11.3, 10.2, 12.2), // green hood
            box(4.7, 14.4, 3.2, 11.3, 16, 12.2),// yellow hood, lower part
            box(4, 3, 1, 5, 4, 2),              // + pin
            box(11, 3, 1, 12, 4, 2),            // - pin
    };
    private static final AABB[] UPPER_BOXES = {
            box(7, 0, 1, 9, 16, 3),             // pole
            box(6.5, 15, 0.5, 9.5, 15.6, 3.5),  // top ring
            box(2, 0, 3, 14, 15, 3.5),          // back plate
            box(4.7, 0, 3.2, 11.3, 2.6, 12.2),  // yellow hood, upper part
            box(4.7, 7.2, 3.2, 11.3, 11.4, 12.2), // red hood
    };
    /** By facing (2D data value) and turn. */
    private static final VoxelShape[][] LOWER_SHAPES = shapes(LOWER_BOXES);
    private static final VoxelShape[][] UPPER_SHAPES = shapes(UPPER_BOXES);

    private TrafficSignal() {
    }

    private static Vec3 px(double x, double y, double z) {
        return new Vec3(x / 16, y / 16, z / 16);
    }

    private static AABB box(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    /** The model is drawn facing south: the blockstate's y rotation for each facing. */
    public static int angleFor(Direction facing) {
        return switch (facing) {
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> 0;
        };
    }

    public static int angleFor(BlockState state) {
        return angleFor(state.getValue(FACING));
    }

    /** The whole turn of the head, in the blockstate {@code y} sense: facing plus the wrench's 45. */
    public static int yaw(BlockState state) {
        return angleFor(state) + (state.hasProperty(TURN) ? state.getValue(TURN).degrees : 0);
    }

    /** {@code model} (block units, south-facing model) turned by {@code yawDegrees} about the block's centre. */
    public static Vec3 rotate(Vec3 model, double yawDegrees) {
        double r = Math.toRadians(yawDegrees);
        double c = Math.cos(r), s = Math.sin(r);
        double dx = model.x - 0.5, dz = model.z - 0.5;
        return new Vec3(0.5 + dx * c - dz * s, model.y, 0.5 + dx * s + dz * c);
    }

    static Vec3 orient(BlockState state, Vec3 model) {
        return rotate(model, yaw(state));
    }

    /** Which way the lamps point (horizontal unit vector, x/z) for a head turned by {@code yawDegrees}. */
    static Vec3 lampDirection(double yawDegrees) {
        double r = Math.toRadians(yawDegrees);
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }

    private static VoxelShape[][] shapes(AABB[] boxes) {
        VoxelShape[][] out = new VoxelShape[4][Turn.values().length];
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (Turn turn : Turn.values()) {
                double yaw = angleFor(facing) + turn.degrees;
                VoxelShape shape = Shapes.empty();
                for (AABB box : boxes) {
                    double minX = 1, minZ = 1, maxX = 0, maxZ = 0;
                    for (double x : new double[]{box.minX, box.maxX}) {
                        for (double z : new double[]{box.minZ, box.maxZ}) {
                            Vec3 p = rotate(new Vec3(x, 0, z), yaw);
                            minX = Math.min(minX, p.x);
                            maxX = Math.max(maxX, p.x);
                            minZ = Math.min(minZ, p.z);
                            maxZ = Math.max(maxZ, p.z);
                        }
                    }
                    // A diagonal box's outline is its turned corners' bounds, kept inside the block.
                    minX = Math.max(0, minX);
                    minZ = Math.max(0, minZ);
                    maxX = Math.min(1, maxX);
                    maxZ = Math.min(1, maxZ);
                    if (maxX > minX && maxZ > minZ) {
                        shape = Shapes.or(shape, Shapes.box(minX, box.minY, minZ, maxX, box.maxY, maxZ));
                    }
                }
                out[facing.get2DDataValue()][turn.ordinal()] = shape.optimize();
            }
        }
        return out;
    }

    private static Turn turnOf(BlockState state) {
        return state.hasProperty(TURN) ? state.getValue(TURN) : Turn.STRAIGHT;
    }

    static VoxelShape lowerShape(BlockState state) {
        return LOWER_SHAPES[state.getValue(FACING).get2DDataValue()][turnOf(state).ordinal()];
    }

    static VoxelShape upperShape(BlockState state) {
        return UPPER_SHAPES[state.getValue(FACING).get2DDataValue()][turnOf(state).ordinal()];
    }

    /** The redstone aspect: 0-5 green, 6-10 yellow, 11-15 red. */
    public static int aspectFor(int signal) {
        return signal >= 11 ? RED_BIT : signal >= 6 ? YELLOW_BIT : GREEN_BIT;
    }

    /** {@code state} with its lamp properties set from {@code lit} and {@code dim} (only those it has). */
    static BlockState withLamps(BlockState state, int lit, boolean dim) {
        if (state.hasProperty(DIM)) {
            state = state.setValue(DIM, dim && lit != 0);
        }
        if (state.hasProperty(RED)) {
            state = state.setValue(RED, (lit & RED_BIT) != 0);
        }
        if (state.hasProperty(YELLOW)) {
            state = state.setValue(YELLOW, (lit & YELLOW_BIT) != 0);
        }
        if (state.hasProperty(GREEN)) {
            state = state.setValue(GREEN, (lit & GREEN_BIT) != 0);
        }
        return state;
    }

    public static int litOf(BlockState state) {
        int lit = 0;
        if (state.hasProperty(RED) && state.getValue(RED)) {
            lit |= RED_BIT;
        }
        if (state.hasProperty(YELLOW) && state.getValue(YELLOW)) {
            lit |= YELLOW_BIT;
        }
        if (state.hasProperty(GREEN) && state.getValue(GREEN)) {
            lit |= GREEN_BIT;
        }
        return lit;
    }

    /** Lamp name for Lua and lang keys. */
    public static String lampName(int bit) {
        return bit == RED_BIT ? "red" : bit == YELLOW_BIT ? "yellow" : "green";
    }
}
