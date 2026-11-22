package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;

/**
 * Which devices hang on a pole, and on what. A device standing against a side
 * of a pole shows a bracket there, its {@link Kind} picked by the device's tag;
 * the device itself stays its own block in the next space over. Brackets are
 * hardware, not wiring, so they show on a pole of either grid.
 *
 * <p>Visible brackets are packed into one long, four side bits per kind (see
 * {@link #bit}), then from bit 24 three bits a side for a component stand-off's
 * plate ({@link #plate}); {@link UtilityPoleBlock#visibleMounts} works them out.</p>
 */
public final class UtilityPoleMounts {
    public enum Kind {
        /**
         * The tall bracket: Power Kits, meters, transformers, resistors, circuit boards, CEE phones and switches,
         * the double / triple wire connectors (CEE's two, CIO's CPG and mini ones), any ladder
         * ({@link #isLadder}, by class, not tag) and a Letterino blade with its base on the pole
         * (either grid, by class). MID only.
         */
        BLOCK("utility_pole_mountable"),
        /** The square plate on two arms: Power Grid's sockets, fixtures, switches, bells, heavy wire connector, the CPG telephone. MID and TOP. */
        FIXTURE("utility_pole_fixtures"),
        /** The high arm a factory light hangs from. MID and TOP. */
        FACTORY_LIGHT("utility_pole_factory_lights"),
        /**
         * The transformer bracket: two uprights and a shelf under the device, for
         * transformers, motors and computer kit (see the tag). MID only. The device
         * stands on the shelf, so which way it faces doesn't matter.
         */
        TRANSFORMER("utility_pole_transformers"),
        /**
         * Only bands, no bracket: a Streetlight in its pole style runs its two arms
         * along the post, and a band below and above them holds them. MID and TOP.
         */
        STREETLIGHT("utility_pole_streetlights"),
        /**
         * The stand-off a circuit element (Electro Energetics' diode, resistors, capacitor,
         * inductor) sits on: a collar, one arm and a plate cut to the element's own body
         * ({@link ComponentPlate}). MID and TOP. The element must stand with its back on
         * the pole (facing away from it), as it does when placed against the pole's side.
         */
        COMPONENT("utility_pole_components");

        public final TagKey<Block> tag;

        Kind(String tag) {
            this.tag = TagKey.create(Registries.BLOCK, CreateInteroperable.rl(tag));
        }

        /** Whether only a MID carries this bracket (a TOP doesn't). */
        public boolean midOnly() {
            return this == BLOCK || this == TRANSFORMER;
        }

        /** Whether the device must face along the side's axis to hang on it. */
        boolean checksFacing() {
            return this != TRANSFORMER;
        }
    }

    /**
     * The plate a {@link Kind#COMPONENT} stand-off ends in, cut to the back of the element's
     * body as Electro Energetics draws it on a wall (1.1.3 models, x 270): {@code x0..x1} across
     * the side, {@code y0..y1} up it, in pixels, drawn south. A rolled element turns its body
     * across; the capacitor's and inductor's bodies are square, so their roll only moves the legs.
     */
    public enum ComponentPlate {
        /** Diode upright: body 4 x 8. */
        UPRIGHT_4X8(6, 4, 10, 12),
        /** Diode rolled: body 8 x 4. */
        ACROSS_8X4(4, 6, 12, 10),
        /** Resistor (and creative resistor) as placed: body 10 x 4. */
        ACROSS_10X4(3, 6, 13, 10),
        /** Resistor rolled: body 4 x 10. */
        UPRIGHT_4X10(6, 3, 10, 13),
        /** Capacitor: can 8 x 8. */
        SQUARE_8(4, 4, 12, 12),
        /** Inductor: end flange 10 x 10. */
        SQUARE_10(3, 3, 13, 13);

        public final int x0, y0, x1, y1;

        ComponentPlate(int x0, int y0, int x1, int y1) {
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
        }

        /** The plate for this element, or null for one the table doesn't know (no stand-off then). */
        @Nullable
        static ComponentPlate of(BlockState state) {
            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            boolean rolled = rolled(state);
            return switch (id) {
                case "diode" -> rolled ? ACROSS_8X4 : UPRIGHT_4X8;
                case "resistor", "creative_resistor" -> rolled ? UPRIGHT_4X10 : ACROSS_10X4;
                case "capacitor" -> SQUARE_8;
                case "inductor" -> SQUARE_10;
                default -> null;
            };
        }

        private static boolean rolled(BlockState state) {
            for (Property<?> property : state.getProperties()) {
                if (property.getName().equals("roll")) {
                    return Boolean.TRUE.equals(state.getValue(property));
                }
            }
            return false;
        }
    }

    private static final Kind[] KINDS = Kind.values();
    private static final ComponentPlate[] PLATES = ComponentPlate.values();
    /**
     * Where a side's {@link ComponentPlate} sits in a packed mounts value (3 bits a side, 0 = none):
     * right after the kinds' bits, so a packed value is 36 bits. A new kind moves this up by 4; the
     * shape cache ({@link UtilityPoleShapes#pole}) and model cache keys hold mounts in a long of its own.
     */
    private static final int PLATE_SHIFT = 4 * KINDS.length;
    /**
     * Devices that stand out from the pole across the side instead of facing along it
     * (Create Railways Navigator's Train Station Clock and Sloped Advanced Display, seen
     * edge-on from the pole): they need their facing at right angles to the side.
     */
    public static final TagKey<Block> SIDEWAYS = TagKey.create(Registries.BLOCK, CreateInteroperable.rl("utility_pole_sideways"));

    private UtilityPoleMounts() {
    }

    /**
     * The bracket {@code neighbour}, standing on the {@code side} of a pole,
     * hangs on, or null. A device with a facing must face along the side's axis
     * (Power Kits face the wall they're on, switches and sockets face away from
     * it, so either way round counts), or across it for the {@link #SIDEWAYS}
     * ones; one without (a factory light) hangs on any side, and so does anything
     * on the transformer bracket's shelf.
     */
    @Nullable
    public static Kind kindAt(BlockState neighbour, Direction side) {
        if (isLadder(neighbour)) {
            // A ladder hangs on the pole's side facing away from it.
            return facingOf(neighbour) == side ? Kind.BLOCK : null;
        }
        if (neighbour.getBlock() instanceof com.cio.createinteroperable.letterino.Letterino.Sign) {
            // A Letterino (either grid) on the tall bracket, as a telephone: a blade whose base is against the pole.
            return com.cio.createinteroperable.letterino.Letterino.baseSide(neighbour) == side.getOpposite() ? Kind.BLOCK : null;
        }
        for (Kind kind : KINDS) {
            if (neighbour.is(kind.tag)) {
                if (!anchor(neighbour) || !onWall(neighbour) || (kind == Kind.STREETLIGHT && !poleStyle(neighbour))) {
                    return null;
                }
                if (kind == Kind.COMPONENT) {
                    return facingOf(neighbour) == side && ComponentPlate.of(neighbour) != null ? kind : null;
                }
                Direction facing = kind.checksFacing() ? facingOf(neighbour) : null;
                return facing == null || (facing.getAxis() == side.getAxis()) != neighbour.is(SIDEWAYS) ? kind : null;
            }
        }
        return null;
    }

    /** Whether {@code stack} places a device that would hang on a pole. */
    public static boolean isDevice(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return false;
        }
        BlockState state = item.getBlock().defaultBlockState();
        if (isLadder(state) || state.getBlock() instanceof com.cio.createinteroperable.letterino.Letterino.Sign) {
            return true;
        }
        for (Kind kind : KINDS) {
            if (state.is(kind.tag)) {
                return true;
            }
        }
        return false;
    }

    /** Any ladder: vanilla's and every mod's built on {@link LadderBlock} (they hang on a pole, see {@code mixin/LadderPoleMixin}). */
    public static boolean isLadder(BlockState state) {
        return state.getBlock() instanceof LadderBlock;
    }

    /**
     * Whether {@code state} is the part of a multiblock device that hangs on the pole:
     * a device with a {@code cell} property (Computercraft CEE Addon's Dish Antenna, 11
     * cells) only by its cell 0, the one placed against the pole. Anything else: yes.
     */
    private static boolean anchor(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("cell")) {
                Object value = state.getValue(property);
                return value instanceof Integer cell ? cell == 0 : "0".equals(String.valueOf(value));
            }
        }
        return true;
    }

    /**
     * A device that can sit on a floor, a wall or a ceiling (a {@code face} property, as
     * vanilla's buttons and the Computercraft CEE Addon's modules, data scriber and
     * signal port have, or Create's {@code double_face}) only hangs on the pole when
     * it's on the wall, i.e. on the pole.
     */
    private static boolean onWall(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("face") || property.getName().equals("double_face")) {
                // "double_face": Create's Nixie Tubes, whose wall can also be "wall_reversed".
                return state.getValue(property) instanceof net.minecraft.util.StringRepresentable face
                        && face.getSerializedName().startsWith("wall");
            }
        }
        return true;
    }

    /** A streetlight's arms only reach the post in its pole style (picked when it's hung on a pole). */
    private static boolean poleStyle(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("style")) {
                return state.getValue(property) instanceof net.minecraft.util.StringRepresentable style
                        && style.getSerializedName().equals("pole");
            }
        }
        return false;
    }

    public static long bit(Kind kind, Direction side) {
        return 1L << (4 * kind.ordinal() + side.get2DDataValue());
    }

    /**
     * The shelf a {@link Kind#TRANSFORMER} bracket ends in: the artist's 14 x 14 one, or for
     * CIO's Compact Transformer a 6 x 6 one cut to its foot (its DOWN face, x 5-11, z 5-11).
     * Kept in the same per-side code as a component's plate (a side holds one bracket).
     */
    public enum TransformerShelf {
        STANDARD, COMPACT;

        static TransformerShelf of(BlockState state) {
            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            return id.equals("createinteroperable:cee_mini_transformer") ? COMPACT : STANDARD;
        }
    }

    /**
     * {@code neighbour}'s bracket on {@code side} packed: its kind bit, and for a
     * {@link Kind#COMPONENT} also its plate (read back with {@link #plate}), for a
     * {@link Kind#TRANSFORMER} its shelf ({@link #shelf}).
     */
    public static long packed(Kind kind, Direction side, BlockState neighbour) {
        long packed = bit(kind, side);
        int code = 0;
        if (kind == Kind.COMPONENT) {
            ComponentPlate plate = ComponentPlate.of(neighbour);
            code = plate == null ? 0 : plate.ordinal() + 1;
        } else if (kind == Kind.TRANSFORMER) {
            code = TransformerShelf.of(neighbour).ordinal();
        }
        return packed | (long) code << (PLATE_SHIFT + 3 * side.get2DDataValue());
    }

    /** The shelf of the transformer bracket on {@code side} (STANDARD when there is none). */
    public static TransformerShelf shelf(long mounts, Direction side) {
        int code = (int) (mounts >>> (PLATE_SHIFT + 3 * side.get2DDataValue())) & 7;
        return has(mounts, Kind.TRANSFORMER, side) && code == TransformerShelf.COMPACT.ordinal()
                ? TransformerShelf.COMPACT : TransformerShelf.STANDARD;
    }

    /** The plate of the component stand-off on {@code side}, or null. */
    @Nullable
    public static ComponentPlate plate(long mounts, Direction side) {
        int code = (int) (mounts >>> (PLATE_SHIFT + 3 * side.get2DDataValue())) & 7;
        return code == 0 ? null : PLATES[code - 1];
    }

    /** The side bits ({@link UtilityPoleLayout#bit}) of {@code mounts} holding a {@code kind} bracket. */
    public static int sides(long mounts, Kind kind) {
        return (int) (mounts >>> (4 * kind.ordinal())) & 15;
    }

    /** One bit per side holding any bracket. */
    public static int anySides(long mounts) {
        int sides = 0;
        for (Kind kind : KINDS) {
            sides |= sides(mounts, kind);
        }
        return sides;
    }

    public static boolean has(long mounts, Kind kind, Direction side) {
        return (mounts & bit(kind, side)) != 0;
    }

    /**
     * The device's facing: vanilla's {@code facing} property, or any other
     * direction property by that name (a mod may declare its own).
     */
    @Nullable
    private static Direction facingOf(BlockState state) {
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.getValue(BlockStateProperties.FACING);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        for (Property<?> property : state.getProperties()) {
            if (property instanceof DirectionProperty direction && property.getName().equals("facing")) {
                return state.getValue(direction);
            }
        }
        return null;
    }
}
