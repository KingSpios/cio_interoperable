package com.cio.createinteroperable.streetlight;

import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * What both Streetlights share, the CEE one and the CPG one: the block state,
 * the 120 V lamp's rating, and the head's geometry. The lamp itself is
 * {@link StreetlightLamp}, the photocell and the light below it
 * {@link StreetlightCore}; each grid's block, block entity (and CEE device)
 * only adds its wiring.
 *
 * <ul>
 *   <li>{@link #FACING} points at whatever the head hangs from (the mount end
 *   is the model's north).</li>
 *   <li>A wrench cycles {@link #STYLE}: straight head, straight head with arms,
 *   the 22.5&deg; angled head with angled arms, and the Utility Pole head. The
 *   arms reach a full block to the north, into whatever it hangs from; the
 *   Utility Pole head's are 6 px shorter, so they stop at the pole post's far
 *   face. Hung on a Utility Pole, it starts as the Utility Pole head.</li>
 *   <li>The pins are the two 1 px cubes under the mount end, left (0) and right (1).</li>
 * </ul>
 */
public final class Streetlight {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    public static final EnumProperty<Bulb> BULB = EnumProperty.create("bulb", Bulb.class);
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    // Every voltage below follows the grid standard's mains centre (com.cio.createinteroperable.grid.GridStandard):
    // 120 V as shipped / at 12-120 V, x2 at 24-240 V, x2.5 at 30-300 V; the burn-out limit narrows
    // to 1.5x the centre under a standard.
    /** Nameplate rating: sets {@link #LAMP_RESISTANCE} (576 &Omega; at 120 V), not the brightness thresholds. */
    public static final double RATED_VOLTAGE = com.cio.createinteroperable.grid.GridStandard.mains(120.0);
    /** Below this it is dark; from here it browns out. */
    public static final double STRIKE_VOLTAGE = com.cio.createinteroperable.grid.GridStandard.mains(98.0);
    /** Fully on from here. */
    public static final double FULL_VOLTAGE = com.cio.createinteroperable.grid.GridStandard.mains(115.0);
    /** Above this, while energised, the bulb burns out. */
    public static final double MAX_VOLTAGE = com.cio.createinteroperable.grid.GridStandard.mainsMax(331.0);
    public static final double RATED_POWER = 25.0;
    /** 120&sup2; / 25 = 576 &Omega;. */
    public static final double LAMP_RESISTANCE = RATED_VOLTAGE * RATED_VOLTAGE / RATED_POWER;

    /**
     * Model variants, in wrench-cycle order: straight head ({@code streetlamp_basic}), straight with arms
     * ({@code streetlamp_straight_arms}, arms dropped 0.1 px against z-fighting) and angled with angled arms
     * ({@code streetlamp_angled_22h}), and the straight head with arms cut to a Utility Pole post
     * ({@code streetlamp_pole_arms}).
     */
    public enum Style implements StringRepresentable {
        STRAIGHT("straight"), STRAIGHT_ARMS("straight_arms"), ANGLED("angled"), POLE("pole");

        private final String name;

        Style(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * What the bulb shows, each its own texture: dark ({@code streetlight}), brownout 98&ndash;115 V
     * ({@code streetlight_brown}), on 115&ndash;331 V ({@code streetlight_on_actual}), burnt out
     * ({@code streetlight_broken}).
     */
    public enum Bulb implements StringRepresentable {
        OFF("off"), BROWN("brown"), ON("on"), BROKEN("broken");

        private final String name;

        Bulb(String name) {
            this.name = name;
        }

        public boolean lit() {
            return this == BROWN || this == ON;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    // Model points in 1/16 voxels at FACING=NORTH on the straight head (streetlamp_basic).
    /** Wire attach points: the centres of the 1 px left_pin / right_pin cubes at the bottom of the north end. */
    public static final Vec3[] PINS = {new Vec3(7.5 / 16, 0.5 / 16, 0.5 / 16), new Vec3(8.5 / 16, 0.5 / 16, 0.5 / 16)};
    /** Slider slot: centred on the sensor puck's top face (the puck is twisted 45&deg;; the slot isn't). */
    public static final Vec3 PUCK_TOP = new Vec3(8 / 16.0, 4.05 / 16, 8 / 16.0);
    /** Middle of bulb_body; where the burn-out arc plays. */
    public static final Vec3 BULB_CENTER = new Vec3(8 / 16.0, 1.5 / 16, 6.6 / 16);
    /**
     * The angled head is the straight head tilted -22.5&deg; about X around this pivot (1/16 voxels, y/z):
     * the earlier angled model's "shift (0, +1.465, -0.623), then tilt about (8, 2.588, 5.75)" folded into one
     * rotation, so every streetlamp_angled_22h element keeps streetlamp_basic's own from/to.
     */
    public static final double TILT_PIVOT_Y = 0.28907 / 16, TILT_PIVOT_Z = 2.37949 / 16;
    public static final double TILT_DEGREES = -22.5;
    private static final double TILT = Math.toRadians(TILT_DEGREES);

    private static final Map<Direction, VoxelShape> FLAT_SHAPES = ShapeRotation.forHorizontalFacing(
            new ShapeRotation.Box(5, 0, 0, 11, 3, 12),            // body, bulb, frame and pins (glass hangs below the block)
            new ShapeRotation.Box(6.6, 3, 6.6, 9.4, 4, 9.4));     // sensor puck, 45 deg twist
    private static final Map<Direction, VoxelShape> ANGLED_SHAPES = ShapeRotation.forHorizontalFacing(
            new ShapeRotation.Box(5, 0, 0, 11, 3.5, 3),           // tilted head, stepped along its length
            new ShapeRotation.Box(5, 0, 3, 11, 5.8, 6),
            new ShapeRotation.Box(5, 0.4, 6, 11, 6.3, 9),
            new ShapeRotation.Box(5, 1.6, 9, 11, 6.5, 12.5));

    private Streetlight() {
    }

    /** The state every Streetlight block registers as its default. */
    public static BlockState defaults(BlockState state) {
        return state.setValue(FACING, Direction.NORTH).setValue(STYLE, Style.STRAIGHT).setValue(BULB, Bulb.OFF).setValue(LIGHT, 0);
    }

    /**
     * Hung on the side of a block, the mount (north) end faces it; placed on a
     * top/bottom face, the mount faces away from the player. Hung on a Utility
     * Pole, it takes the Utility Pole head, its arms meeting the post.
     */
    public static BlockState placement(BlockState defaults, BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked.getOpposite() : context.getHorizontalDirection();
        BlockState state = defaults.setValue(FACING, facing);
        boolean onPole = clicked.getAxis().isHorizontal()
                && context.getLevel().getBlockState(context.getClickedPos().relative(facing)).getBlock() instanceof UtilityPoleBlock;
        return onPole ? state.setValue(STYLE, Style.POLE) : state;
    }

    public static VoxelShape shape(BlockState state) {
        return (state.getValue(STYLE) == Style.ANGLED ? ANGLED_SHAPES : FLAT_SHAPES).get(state.getValue(FACING));
    }

    /** Degrees about +Y a blockstate "y" rotation turns the model by for this state (north 0, east 90, ...). */
    public static int angleFor(BlockState state) {
        return switch (state.getValue(FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    /** Maps a default-frame (FACING=NORTH, straight head) point onto this state's style and facing. */
    public static Vec3 orient(BlockState state, Vec3 point) {
        if (state.getValue(STYLE) == Style.ANGLED) {
            point = tilt(point);
        }
        double dx = point.x - 0.5, dz = point.z - 0.5;
        return switch (angleFor(state)) {
            case 90 -> new Vec3(0.5 - dz, point.y, 0.5 + dx);
            case 180 -> new Vec3(0.5 - dx, point.y, 0.5 - dz);
            case 270 -> new Vec3(0.5 + dz, point.y, 0.5 - dx);
            default -> point;
        };
    }

    /** The same X rotation Minecraft applies to the angled model's elements (y' = y cos - z sin, z' = y sin + z cos). */
    private static Vec3 tilt(Vec3 p) {
        double dy = p.y - TILT_PIVOT_Y, dz = p.z - TILT_PIVOT_Z;
        double cos = Math.cos(TILT), sin = Math.sin(TILT);
        return new Vec3(p.x, TILT_PIVOT_Y + dy * cos - dz * sin, TILT_PIVOT_Z + dy * sin + dz * cos);
    }

    /** 50% at the 98 V strike, rising linearly to 100% at 115 V. */
    public static double effectiveness(double voltage) {
        double t = (voltage - STRIKE_VOLTAGE) / (FULL_VOLTAGE - STRIKE_VOLTAGE);
        return 0.5 + 0.5 * Math.max(0.0, Math.min(1.0, t));
    }
}
