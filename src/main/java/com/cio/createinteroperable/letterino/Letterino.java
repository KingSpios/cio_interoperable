package com.cio.createinteroperable.letterino;

import com.cio.createinteroperable.CIOTooltips;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import com.cio.createinteroperable.letterino.client.LetterinoClient;

/**
 * Everything about a Letterino block that doesn't depend on the grid it is wired to: its block state
 * ({@link #FACING}, {@link #OFFSET}, {@link #MOUNT}, {@link #PLATE}), chains, placement, the slab shape,
 * the two pins' places and names, the screen opening. The CEE Letterino ({@code cee.LetterinoBlock})
 * and the Power Grid one ({@code cpg.CpgLetterinoBlock}) are thin shells over this and share
 * {@link LetterinoBlockEntity}; the two never chain together (a chain is one block type).
 *
 * <p>The model's bottom (base plate and pins) is its back and goes against the clicked face: on a floor
 * it stands facing the player, under a ceiling it hangs, on a wall it sticks out as a blade and stacks
 * into a vertical column ({@link Mount}); on a Utility Pole's side it hangs on the tall bracket. Placed
 * against another Letterino it copies that one's orientation. A wrench cycles the offset.</p>
 */
public final class Letterino {
    /** Implemented by both grids' Letterino blocks. */
    public interface Sign {
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Offset> OFFSET = EnumProperty.create("offset", Offset.class);
    public static final EnumProperty<Mount> MOUNT = EnumProperty.create("mount", Mount.class);
    /**
     * The model's base plate is drawn. Mirrors the panel's {@code hidePlate} setting (the block entity
     * keeps it in step) so the baked model can leave the plate out; the pins and the pick box stay.
     */
    public static final BooleanProperty PLATE = BooleanProperty.create("plate");
    /** Longest chain: a longer row is read as several chains of this many. */
    public static final int MAX_CHAIN = 32;

    /** Where in its cell the sign stands (model coordinates, facing south). */
    public enum Offset implements StringRepresentable {
        /** Against the north wall of the cell (the model {@code letterino_north}). */
        BACK("back", 0, 6, 3.1),
        MIDDLE("middle", 5, 11, 8.1),
        /** Against the south wall of the cell (the model {@code letterino_south}). */
        FRONT("front", 10, 16, 13.1);

        private final String name;
        /** The block's depth in px (z, facing south) and the z of its lettering plane. */
        public final int z0, z1;
        public final double plane;

        Offset(String name, int z0, int z1, double plane) {
            this.name = name;
            this.z0 = z0;
            this.z1 = z1;
            this.plane = plane;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * How the sign is mounted and which way its text runs. {@code modelRoll} turns the model about the
     * display's normal (degrees, counter-clockwise as seen from the front; blockstate rotations can't
     * do a quarter roll, so the rolled models are their own files) and so says where its base (the
     * model's bottom, its back) points; {@code textRoll} turns the lettering the same way.
     *
     * <ul>
     *   <li>{@link #ROW}: standing on a floor, text left to right (the original sign).</li>
     *   <li>{@link #HANGING}: under a ceiling, model upside down (base on top), text upright.</li>
     *   <li>{@link #HANGING_FLIPPED}: the same, with the text turned upside down.</li>
     *   <li>Columns: a blade sticking out of a wall, base against the wall on the viewer's left
     *   ({@link #COLUMN_DOWN}, {@link #COLUMN_UP_BASE_LEFT}) or right ({@link #COLUMN_UP},
     *   {@link #COLUMN_DOWN_BASE_RIGHT}); text turned a quarter, read bottom-up or top-down.</li>
     * </ul>
     *
     * A chain always starts where its text starts, so panels, locking and "a new block copies the one
     * before it" follow the reading order whatever the mount.
     */
    public enum Mount implements StringRepresentable {
        ROW("row", 0, 0),
        HANGING("hanging", 180, 0),
        HANGING_FLIPPED("hanging_flipped", 180, 180),
        COLUMN_UP("column_up", 90, 90),
        COLUMN_DOWN("column_down", 270, 270),
        COLUMN_UP_BASE_LEFT("column_up_base_left", 270, 90),
        COLUMN_DOWN_BASE_RIGHT("column_down_base_right", 90, 270);

        private final String name;
        public final int modelRoll, textRoll;

        Mount(String name, int modelRoll, int textRoll) {
            this.name = name;
            this.modelRoll = modelRoll;
            this.textRoll = textRoll;
        }

        /** The text runs up or down (turned a quarter). */
        public boolean column() {
            return textRoll % 180 == 90;
        }

        public boolean hanging() {
            return this == HANGING || this == HANGING_FLIPPED;
        }

        /** The text reads the second way: top-down in a column, upside down on a hanging sign. */
        public boolean secondDirection() {
            return textRoll == 270 || textRoll == 180;
        }

        /** The other text direction of the same mount, base where it was (bottom-up / top-down, upright / upside down); a row has none. */
        public Mount reversed() {
            return switch (this) {
                case HANGING -> HANGING_FLIPPED;
                case HANGING_FLIPPED -> HANGING;
                case COLUMN_UP -> COLUMN_DOWN_BASE_RIGHT;
                case COLUMN_DOWN_BASE_RIGHT -> COLUMN_UP;
                case COLUMN_DOWN -> COLUMN_UP_BASE_LEFT;
                case COLUMN_UP_BASE_LEFT -> COLUMN_DOWN;
                default -> ROW;
            };
        }

        /** Where the model's base (its bottom, the side it is mounted by) points on a sign facing {@code facing}. */
        public Direction baseSide(Direction facing) {
            return switch (modelRoll) {
                case 90 -> facing.getCounterClockWise();
                case 180 -> Direction.UP;
                case 270 -> facing.getClockWise();
                default -> Direction.DOWN;
            };
        }

        /** The direction text reads in (the chain grows) on a sign facing {@code facing}. */
        public Direction textRight(Direction facing) {
            return switch (textRoll) {
                case 90 -> Direction.UP;
                case 180 -> facing.getClockWise();
                case 270 -> Direction.DOWN;
                default -> facing.getCounterClockWise();
            };
        }

        /** Where the tops of the letters point: taller lettering grows into the blocks this way. */
        public Direction textUp(Direction facing) {
            return switch (textRoll) {
                case 90 -> facing.getClockWise();
                case 180 -> Direction.DOWN;
                case 270 -> facing.getCounterClockWise();
                default -> Direction.UP;
            };
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Where a block sits in its chain. {@code head} is the first block (as text reads) of its (up to 32) segment. */
    public record Chain(int index, int length, BlockPos head, Direction right) {
    }

    private Letterino() {
    }

    /** The default state of a Letterino block: facing south, at the back, a row, plate shown. */
    public static BlockState defaultState(BlockState state) {
        return state.setValue(FACING, Direction.SOUTH).setValue(OFFSET, Offset.BACK).setValue(MOUNT, Mount.ROW).setValue(PLATE, true);
    }

    /** Where this sign's base (its back) points: a wall-mounted blade's points at the wall. */
    public static Direction baseSide(BlockState state) {
        return state.getValue(MOUNT).baseSide(state.getValue(FACING));
    }

    // --- chains ---------------------------------------------------------------------------

    private static boolean joins(BlockGetter level, BlockPos pos, BlockState mine) {
        if (level instanceof LevelReader reader && !reader.hasChunkAt(pos)) {
            return false;
        }
        return sameSign(level.getBlockState(pos), mine);
    }

    /** Same block, facing, offset and mount: the two can stand in one chain. */
    public static boolean sameSign(BlockState other, BlockState mine) {
        return other.is(mine.getBlock()) && other.getValue(FACING) == mine.getValue(FACING)
                && other.getValue(OFFSET) == mine.getValue(OFFSET) && other.getValue(MOUNT) == mine.getValue(MOUNT);
    }

    /** The direction this block's text reads in (its chain grows): see {@link Mount#textRight}. */
    public static Direction textRight(BlockState state) {
        return state.getValue(MOUNT).textRight(state.getValue(FACING));
    }

    /** Where the tops of this block's letters point. */
    public static Direction textUp(BlockState state) {
        return state.getValue(MOUNT).textUp(state.getValue(FACING));
    }

    /**
     * The chain {@code pos} belongs to, read from block states only (so a client sees it too). Text
     * reads left to right as seen from the front (in a column up or down, hanging upside down right to
     * left: {@link Mount}); a row of more than {@link #MAX_CHAIN} is cut into chains of that many from
     * the end its text starts at.
     */
    public static Chain chain(BlockGetter level, BlockPos pos, BlockState state) {
        Direction right = textRight(state);
        int before = 0;
        while (before < 255 && joins(level, pos.relative(right.getOpposite(), before + 1), state)) {
            before++;
        }
        int after = 0;
        while (after < 255 && joins(level, pos.relative(right, after + 1), state)) {
            after++;
        }
        int total = before + 1 + after;
        int segment = before / MAX_CHAIN;
        int index = before - segment * MAX_CHAIN;
        int length = Math.min(MAX_CHAIN, total - segment * MAX_CHAIN);
        return new Chain(index, length, pos.relative(right, -index), right);
    }

    // --- placement and use --------------------------------------------------------------------

    /**
     * The model's <b>bottom</b> (the base plate and pins) is its back: it goes against whatever face was
     * clicked. On a floor: stands, facing the player. Under a ceiling: hangs, facing the player. On a
     * wall: the base goes against the wall and the sign sticks out of it like a blade, front towards the
     * player, text read top-down (the screen turns it bottom-up); blocks stacked up the wall form one
     * column. Against another Letterino: copies its orientation.
     */
    public static BlockState placement(Block self, BlockPlaceContext context) {
        BlockState base = defaultState(self.defaultBlockState());
        Direction face = context.getClickedFace();
        BlockPos clickedPos = context.getClickedPos().relative(face.getOpposite());
        BlockState clicked = context.getLevel().getBlockState(clickedPos);
        if (clicked.is(self)) {
            return base.setValue(FACING, clicked.getValue(FACING)).setValue(OFFSET, clicked.getValue(OFFSET))
                    .setValue(MOUNT, clicked.getValue(MOUNT));
        }
        if (face.getAxis().isHorizontal()) {
            return onWall(self, context, face.getOpposite());
        }
        BlockState facingPlayer = base.setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(OFFSET, Offset.MIDDLE);
        return face == Direction.DOWN ? facingPlayer.setValue(MOUNT, Mount.HANGING) : facingPlayer;
    }

    /**
     * A blade sign with its base towards {@code wall}. A column on the same wall just above or below
     * (base on the same side) is continued as it is; otherwise the front turns to the player's side.
     */
    private static BlockState onWall(Block self, BlockPlaceContext context, Direction wall) {
        BlockPos pos = context.getClickedPos();
        for (Direction d : new Direction[]{Direction.UP, Direction.DOWN}) {
            BlockState other = context.getLevel().getBlockState(pos.relative(d));
            if (other.is(self) && other.getValue(MOUNT).column()
                    && other.getValue(MOUNT).baseSide(other.getValue(FACING)) == wall) {
                return defaultState(self.defaultBlockState()).setValue(FACING, other.getValue(FACING)).setValue(OFFSET, other.getValue(OFFSET))
                        .setValue(MOUNT, other.getValue(MOUNT));
            }
        }
        Direction facing = wall.getClockWise();
        if (context.getPlayer() != null) {
            Vec3 toPlayer = context.getPlayer().position().subtract(Vec3.atCenterOf(pos));
            if (toPlayer.x * facing.getStepX() + toPlayer.z * facing.getStepZ() < 0) {
                facing = facing.getOpposite();
            }
        }
        // the base on the viewer's right is the model rolled a quarter counter-clockwise, on the left clockwise
        Mount mount = wall == facing.getCounterClockWise() ? Mount.COLUMN_DOWN_BASE_RIGHT : Mount.COLUMN_DOWN;
        return defaultState(self.defaultBlockState()).setValue(FACING, facing).setValue(OFFSET, Offset.MIDDLE).setValue(MOUNT, mount);
    }

    /**
     * An empty hand on the sign's <em>front</em> opens the chain's screen. Any other face (the back,
     * where the pins are, the top, the sides) and any item in hand pass through, so wires, wrenches and
     * either grid's tools reach the pins.
     */
    public static InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (hit.getDirection() != state.getValue(FACING) || !player.getMainHandItem().isEmpty()
                || !(level.getBlockEntity(pos) instanceof LetterinoBlockEntity)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            LetterinoClient.openScreen(pos);
        }
        return InteractionResult.SUCCESS;
    }

    // --- shape and pins ---------------------------------------------------------------------

    /** The slab is square on the display's face, so a roll leaves it as it is. */
    public static VoxelShape shape(BlockState state) {
        Offset o = state.getValue(OFFSET);
        double a = o.z0 / 16.0, b = o.z1 / 16.0;
        return switch (state.getValue(FACING)) {
            case SOUTH -> Shapes.box(0, 0, a, 1, 1, b);
            case NORTH -> Shapes.box(0, 0, 1 - b, 1, 1, 1 - a);
            case WEST -> Shapes.box(1 - b, 0, 0, 1 - a, 1, 1);
            default -> Shapes.box(a, 0, 0, b, 1, 1);
        };
    }

    /** The model's two {@code power_pin} cubes (facing south, px): x 1-2 and 14-15, y 0-1, depth from the offset. */
    private static final double[] PIN_X = {1.5, 14.5};

    /** Where pin {@code id} (0 or 1) sits, in block units inside the block: rolled like the model, turned like the blockstate. */
    public static Vec3 pinPosition(BlockState state, int id) {
        Offset o = state.getValue(OFFSET);
        // Facing south: pin at (x, 0.5 px, z0 + 0.5). Roll it about the display's normal like the model,
        // then turn about the block's centre like the blockstate's y rotation.
        double x = PIN_X[id] / 16.0 - 0.5;
        double y = 0.5 / 16.0 - 0.5;
        double z = (o.z0 + 0.5) / 16.0 - 0.5;
        for (int i = 0; i < state.getValue(MOUNT).modelRoll / 90; i++) {
            double nx = -y, ny = x;
            x = nx;
            y = ny;
        }
        int quarter = switch (state.getValue(FACING)) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
        for (int i = 0; i < quarter; i++) {
            double nx = -z, nz = x;
            x = nx;
            z = nz;
        }
        return new Vec3(x + 0.5, y + 0.5, z + 0.5);
    }

    /** Pin names as seen from the front after the roll: the model's left pin (id 0) may sit at the bottom, right or top. */
    public static MutableComponent pinLabel(BlockState state, int id) {
        String[] names = {"left", "bottom", "right", "top"};
        int quarter = (state.getValue(MOUNT).modelRoll / 90 + (id == 0 ? 0 : 2)) % 4;
        return Component.translatable("createinteroperable.letterino.node." + names[quarter]);
    }

    /** The item tooltip lines both grids share ({@code rating} is the grid's own rating line). */
    public static void tooltip(List<Component> tooltip, Component summary, Component rating) {
        CIOTooltips.summary(tooltip, summary);
        CIOTooltips.details(tooltip, rating,
                Component.translatable("block.createinteroperable.letterino.tooltip.chain"),
                Component.translatable("block.createinteroperable.letterino.tooltip.mounts"),
                Component.translatable("block.createinteroperable.letterino.tooltip.wrench"));
    }
}
