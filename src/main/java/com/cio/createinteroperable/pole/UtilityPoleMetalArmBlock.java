package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.ShapeRotation.Box;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Utility Pole's metal arm: a flat iron arm on a slanted brace, standing out
 * from a MID or TOP side, and a line of them: a girder between two poles.
 *
 * <p>Iron Bars on a free side put up the short arm ({@link Part#SHORT}, braced at
 * 45 degrees, one block out); Iron Bars again, on the arm or on that side of the pole,
 * lengthen it to two blocks ({@link Part#LONG_NEAR} + {@link Part#LONG_FAR}, braced at
 * 22.5 degrees), and on past that one block at a time ({@link Part#SPAN}) up to
 * {@link #MAX_RUN} blocks. A line that reaches another pole (or the end of another
 * pole's arm) becomes a <b>substation</b> girder: against each pole an arm with rails on
 * top and underneath (the short one up to 5 blocks wide, the long one 6 and 7 wide), and
 * free-standing girder blocks ({@link Part#SPAN}, rails top and bottom on two posts)
 * between them. An arm longer than two blocks keeps its rails top and underneath too. Which block is which part is
 * worked out from the whole line ({@link #settle}), never chosen by hand.</p>
 *
 * <p>The rails sit on top ({@link Style#UP}), underneath ({@link Style#INV}, braced
 * upwards) or both; the wrench steps through them. A block hung underneath an
 * {@code UP} arm adds the rails underneath for it ({@link #HUNG}).</p>
 *
 * <p>Each arm block is its own block in its own space; the pole draws the clamp, the
 * bolts and the foot of the brace on its own side ({@link #armsAt}). The models are
 * the artist's {@code utility_pole_metal_arms_*.json} and
 * {@code utility_pole_with_arms_*.json} cut per block by scratch scripts; a slanted
 * brace is cut across its length where it crosses a block border, so its corners
 * overhang the border by under a pixel.</p>
 *
 * <p>The arm's top is a platform (a full top slab) and its rails underneath a ceiling
 * (a full bottom slab): connectors, gauges and transformers stand on it or hang under
 * it, without a pole bracket of their own from the pole beside them ({@link #onArm}).
 * No wire nodes, no grid: one block serves both grids' poles. Each arm block is one
 * Iron Bars; it gives it back when taken off or broken.</p>
 */
public class UtilityPoleMetalArmBlock extends Block implements IWrenchable {
    /** Points away from the pole that holds it (in a girder, the nearer one). */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final EnumProperty<Style> STYLE = EnumProperty.create("style", Style.class);
    /** Something hangs underneath: an {@link Style#UP} arm shows its rails underneath too. */
    public static final BooleanProperty HUNG = BooleanProperty.create("hung");
    /** The wrench chose the style: a block underneath no longer adds rails underneath on its own. */
    public static final BooleanProperty MANUAL = BooleanProperty.create("manual");
    /** The longest line of arm blocks, and so the widest gap a girder spans. */
    public static final int MAX_RUN = 7;
    /** The widest gap a girder spans with plain spans; 6 and 7 get long arms at the ends. */
    private static final int PLAIN_GIRDER = 5;

    public enum Part implements StringRepresentable {
        /** The 45-degree arm, one block out. */
        SHORT("short"),
        /** The 22.5-degree arm's block next to the pole. */
        LONG_NEAR("long_near"),
        /** The 22.5-degree arm's outer block, where its brace ends. */
        LONG_FAR("long_far"),
        /** A girder block: rails top and bottom on two posts. */
        SPAN("span");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public enum Style implements StringRepresentable {
        UP("up"), INV("inv"), BOTH("both");

        private final String name;

        Style(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        Style next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** The arm's top, rails and plates (y 14-16, z 5-11), drawn facing west; and the rails underneath. */
    private static final Box RAILS = new Box(0, 14, 5, 16, 16, 11);
    private static final Box RAILS_UNDER = new Box(0, 0, 5, 16, 2, 11);
    private static final Box GIRDER = new Box(0, 0, 5, 16, 16, 11);
    /** By {@link #shapeIndex}: the outline of each part with its rails. */
    private static final Map<Integer, Map<Direction, VoxelShape>> SHAPES = new HashMap<>();
    private static final Map<Integer, Map<Direction, VoxelShape>> COLLISION = new HashMap<>();
    /** What blocks placed on the arm stand on, and what blocks hung under it hang from. */
    private static final VoxelShape TOP_SLAB = Block.box(0, 14, 0, 16, 16, 16);
    private static final VoxelShape BOTTOM_SLAB = Block.box(0, 0, 0, 16, 2, 16);
    private static final VoxelShape BOTH_SLABS = Shapes.or(TOP_SLAB, BOTTOM_SLAB);

    static {
        // The braces, roughly. Up: 45 degrees from the pole's side up to y 14.6 at x 11.3; 22.5 degrees
        // from y 6.4 at the pole's side to y 15 at x 11.2 of the far block. Underneath: up to the pole,
        // from y 1.1 at x 8.6 (45) / from y 0.5 at x 10.1 of the far block (22.5).
        Map<Part, Box[]> up = Map.of(
                Part.SHORT, new Box[]{new Box(10.5, 10, 5.5, 16, 14, 10.5)},
                Part.LONG_NEAR, new Box[]{new Box(0, 10.5, 5.5, 8, 14, 10.5), new Box(8, 6.5, 5.5, 16, 10.5, 10.5)},
                Part.LONG_FAR, new Box[]{new Box(11, 12.5, 5.5, 16, 14, 10.5)});
        Map<Part, Box[]> under = Map.of(
                Part.SHORT, new Box[]{new Box(8, 2, 5.5, 16, 5.2, 10.5)},
                Part.LONG_NEAR, new Box[]{new Box(0, 2, 5.5, 8, 7.3, 10.5), new Box(8, 5.2, 5.5, 16, 10.6, 10.5)},
                Part.LONG_FAR, new Box[]{new Box(10, 2, 5.5, 16, 3.5, 10.5)});
        for (Part part : Part.values()) {
            for (int rails = 1; rails < 4; rails++) {
                boolean top = (rails & 1) != 0, bottom = (rails & 2) != 0;
                List<Box> outline = new ArrayList<>(), collision = new ArrayList<>();
                if (part == Part.SPAN) {
                    outline.add(GIRDER);
                    collision.add(GIRDER);
                } else {
                    if (top) {
                        outline.add(RAILS);
                        outline.addAll(List.of(up.get(part)));
                        collision.add(RAILS);
                    }
                    if (bottom) {
                        outline.add(RAILS_UNDER);
                        outline.addAll(List.of(under.get(part)));
                        collision.add(RAILS_UNDER);
                    }
                }
                SHAPES.put(part.ordinal() * 4 + rails, ShapeRotation.forHorizontalFacing(Direction.WEST, outline.toArray(Box[]::new)));
                COLLISION.put(part.ordinal() * 4 + rails, ShapeRotation.forHorizontalFacing(Direction.WEST, collision.toArray(Box[]::new)));
            }
        }
    }

    public UtilityPoleMetalArmBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.WEST).setValue(PART, Part.SHORT)
                .setValue(STYLE, Style.UP).setValue(HUNG, false).setValue(MANUAL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, STYLE, HUNG, MANUAL);
    }

    /** Whether {@code stack} puts up or lengthens a metal arm. */
    public static boolean isArmItem(ItemStack stack) {
        return stack.is(Items.IRON_BARS);
    }

    /** Whether the arm block shows its rails on top. */
    public static boolean railsOnTop(BlockState state) {
        return state.getValue(PART) == Part.SPAN || state.getValue(STYLE) != Style.INV;
    }

    /** Whether the arm block shows its rails underneath. */
    public static boolean railsUnderneath(BlockState state) {
        return state.getValue(PART) == Part.SPAN || state.getValue(STYLE) != Style.UP || state.getValue(HUNG);
    }

    private static int shapeIndex(BlockState state) {
        return state.getValue(PART).ordinal() * 4 + (railsOnTop(state) ? 1 : 0) + (railsUnderneath(state) ? 2 : 0);
    }

    // --- What the pole beside it sees ---------------------------------

    /** The 45-degree arm, the 22.5-degree one ({@link #armsAt}'s low two bits). */
    public static final int ARM_45 = 1, ARM_22 = 2;
    /** {@link #armsAt}'s flags: the rails on top / underneath. */
    public static final int ON_TOP = 4, UNDERNEATH = 8;

    /**
     * What the pole's {@code side} holds of the arm block {@code state} next to it, as
     * {@link #armsAt} packs it per side, 0 when nothing: a short or long arm standing out
     * from this pole (a girder's free-standing blocks never touch a pole).
     */
    public static int armCode(BlockState state, Direction side) {
        if (!(state.getBlock() instanceof UtilityPoleMetalArmBlock)) {
            return 0;
        }
        Direction facing = state.getValue(FACING);
        int kind = switch (state.getValue(PART)) {
            case SHORT -> facing == side ? ARM_45 : 0;
            case LONG_NEAR -> facing == side ? ARM_22 : 0;
            case SPAN, LONG_FAR -> 0;
        };
        return kind == 0 ? 0 : kind | (railsOnTop(state) ? ON_TOP : 0) | (railsUnderneath(state) ? UNDERNEATH : 0);
    }

    /** Whether {@code state} is a metal arm's block next to a pole, held by the pole's {@code side}. */
    public static boolean standsOut(BlockState state, Direction side) {
        return armCode(state, side) != 0;
    }

    /** The metal arms on the pole at {@code pos}, 4 bits a side ({@link UtilityPoleLayout#bit} order): see {@link #armCode}. */
    public static int armsAt(BlockGetter level, BlockPos pos) {
        int arms = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            arms |= armCode(level.getBlockState(pos.relative(side)), side) << (4 * side.get2DDataValue());
        }
        return arms;
    }

    /** One side's {@link #armCode} from {@link #armsAt}'s value. */
    public static int armOn(int arms, Direction side) {
        return arms >> (4 * side.get2DDataValue()) & 15;
    }

    /** One bit per side ({@link UtilityPoleLayout#bit}) holding a metal arm, from {@link #armsAt}'s value. */
    public static int sides(int arms) {
        int sides = 0;
        for (int i = 0; i < 4; i++) {
            if ((arms >> (4 * i) & 15) != 0) {
                sides |= 1 << i;
            }
        }
        return sides;
    }

    /**
     * Whether the block at {@code pos} stands on an arm's top rails or hangs from its rails
     * underneath (so the pole beside it shows no bracket for it).
     */
    public static boolean onArm(BlockGetter level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below()), above = level.getBlockState(pos.above());
        return below.getBlock() instanceof UtilityPoleMetalArmBlock && railsOnTop(below)
                || above.getBlock() instanceof UtilityPoleMetalArmBlock && railsUnderneath(above);
    }

    // --- The line of arm blocks ---------------------------------------

    private static boolean isArm(BlockState state, Direction.Axis axis) {
        return state.getBlock() instanceof UtilityPoleMetalArmBlock && state.getValue(FACING).getAxis() == axis;
    }

    private static boolean isPole(BlockState state) {
        return state.getBlock() instanceof UtilityPoleBlock<?>;
    }

    /** A line of arm blocks along {@code dir}'s axis, {@code lo} its end towards {@code -dir}. */
    record Run(BlockPos lo, Direction dir, int length, boolean poleAtLo, boolean poleAtHi) {
        BlockPos at(int i) {
            return lo.relative(dir, i);
        }

        boolean girder() {
            return poleAtLo && poleAtHi;
        }
    }

    /** The line of arm blocks through {@code pos} along {@code axis} (at most a little over {@link #MAX_RUN} looked at). */
    static Run runAt(BlockGetter level, BlockPos pos, Direction.Axis axis) {
        Direction dir = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        BlockPos lo = pos;
        for (int i = 0; i <= MAX_RUN && isArm(level.getBlockState(lo.relative(dir.getOpposite())), axis); i++) {
            lo = lo.relative(dir.getOpposite());
        }
        int length = 1;
        while (length <= MAX_RUN && isArm(level.getBlockState(lo.relative(dir, length)), axis)) {
            length++;
        }
        return new Run(lo, dir, length, isPole(level.getBlockState(lo.relative(dir.getOpposite()))),
                isPole(level.getBlockState(lo.relative(dir, length))));
    }

    /** How many arm blocks follow on from {@code pos} (exclusive) along {@code dir}. */
    private static int armsBeyond(BlockGetter level, BlockPos pos, Direction dir) {
        int n = 0;
        while (n <= MAX_RUN && isArm(level.getBlockState(pos.relative(dir, n + 1)), dir.getAxis())) {
            n++;
        }
        return n;
    }

    /** Something hangs under {@code pos} that wants the rails underneath (another arm doesn't). */
    private static boolean loadBelow(BlockGetter level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return !below.canBeReplaced() && !(below.getBlock() instanceof UtilityPoleMetalArmBlock);
    }

    /**
     * What each block of the line should be, from where its poles are: a girder between
     * two poles, else an arm out from its one pole (short; long; long and spans past it).
     * Null where the line has no pole (it is coming down).
     */
    static BlockState[] layout(BlockGetter level, Run run) {
        int n = run.length();
        BlockState[] now = new BlockState[n];
        for (int i = 0; i < n; i++) {
            now[i] = level.getBlockState(run.at(i));
        }
        BlockState[] want = new BlockState[n];
        if (run.girder() && n <= MAX_RUN) {
            boolean longEnds = n > PLAIN_GIRDER;
            for (int i = 0; i < n; i++) {
                int fromNearer = Math.min(i, n - 1 - i);
                Direction facing = i < (n + 1) / 2 ? run.dir() : run.dir().getOpposite();
                // Up to 5 wide: a short (45-degree) arm against each pole, free-standing spans between;
                // 6 and 7 wide: a long (22.5-degree) arm against each pole. A 1-wide gap is one short arm.
                Part part = fromNearer == 0 ? (longEnds ? Part.LONG_NEAR : Part.SHORT)
                        : longEnds && fromNearer == 1 ? Part.LONG_FAR : Part.SPAN;
                BlockState state = now[i].setValue(FACING, facing).setValue(PART, part).setValue(HUNG, false);
                want[i] = part == Part.SPAN ? state : state.setValue(STYLE, Style.BOTH);
            }
            return want;
        }
        if (!run.poleAtLo() && !run.poleAtHi()) {
            return want;
        }
        // Out from the one pole: j counts from the pole.
        Direction out = run.poleAtLo() ? run.dir() : run.dir().getOpposite();
        int nearIndex = run.poleAtLo() ? 0 : n - 1;
        Style style = now[nearIndex].getValue(STYLE);
        int armBlocks = Math.min(n, 2);
        boolean hung = false;
        // The wrench's choice (on the near block) prevails over the automatic hang.
        boolean manual = now[nearIndex].getValue(MANUAL);
        for (int j = 0; !manual && j < armBlocks; j++) {
            hung |= loadBelow(level, run.at(run.poleAtLo() ? j : n - 1 - j));
        }
        for (int j = 0; j < n; j++) {
            int i = run.poleAtLo() ? j : n - 1 - j;
            Part part = j >= 2 ? Part.SPAN : j == 1 ? Part.LONG_FAR : n == 1 ? Part.SHORT : Part.LONG_NEAR;
            // Spans past the long arm hang off it: its rails go on top and underneath.
            want[i] = now[i].setValue(FACING, out).setValue(PART, part).setValue(STYLE, n > 2 ? Style.BOTH : style)
                    .setValue(HUNG, part != Part.SPAN && hung).setValue(MANUAL, manual);
        }
        return want;
    }

    /** Sets every block of the line through {@code pos} to its part in the line. */
    static void settle(Level level, BlockPos pos, Direction.Axis axis) {
        Run run = runAt(level, pos, axis);
        BlockState[] want = layout(level, run);
        for (int i = 0; i < want.length; i++) {
            if (want[i] != null && level.getBlockState(run.at(i)) != want[i]) {
                level.setBlock(run.at(i), want[i], Block.UPDATE_ALL);
            }
        }
    }

    // --- Staying up ---------------------------------------------------

    /** The line it is part of hangs on a pole at one end or both. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Run run = runAt(level, pos, state.getValue(FACING).getAxis());
        return run.poleAtLo() || run.poleAtHi();
    }

    /** A change along the line, or underneath, re-settles the line next tick. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        if (!level.isClientSide() && (direction == Direction.DOWN || direction.getAxis() == state.getValue(FACING).getAxis())
                && !level.getBlockTicks().hasScheduledTick(pos, this)) {
            level.scheduleTick(pos, this, 1);
        }
        return state;
    }

    /** Falls (giving its Iron Bars back) when its line lost its poles; else the line takes its new shape. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!canSurvive(state, level, pos)) {
            level.destroyBlock(pos, true);
            return;
        }
        settle(level, pos, state.getValue(FACING).getAxis());
    }

    // --- Shape --------------------------------------------------------

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(shapeIndex(state)).get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISION.get(shapeIndex(state)).get(state.getValue(FACING));
    }

    /** A solid top over top rails and a solid bottom under rails underneath, so devices stand on or hang from the arm. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        boolean top = railsOnTop(state), bottom = railsUnderneath(state);
        return top && bottom ? BOTH_SLABS : top ? TOP_SLAB : BOTTOM_SLAB;
    }

    @Override
    protected VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    // --- Putting up, lengthening, restyling, taking off --------------

    /** A short arm on the pole at {@code polePos}'s {@code side} (the caller checked the side is free). */
    static ItemInteractionResult putUp(ItemStack stack, Level level, BlockPos polePos, Player player, Direction side) {
        BlockPos armPos = polePos.relative(side);
        if (!level.getBlockState(armPos).canBeReplaced()) {
            return UtilityPoleBlock.deny(level, polePos, player, Lang.component("utility_pole.no_room_for_metal_arm"));
        }
        if (1 + armsBeyond(level, armPos, side) > MAX_RUN) {
            return UtilityPoleBlock.deny(level, polePos, player, Lang.component("utility_pole.metal_arm_full"));
        }
        if (!level.isClientSide) {
            UtilityPoleBlock.fitted(stack, level, armPos, player);
            level.setBlockAndUpdate(armPos, CIOBlocks.UTILITY_POLE_METAL_ARM.get().defaultBlockState().setValue(FACING, side));
            settle(level, armPos, side.getAxis());
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        return isArmItem(stack) ? lengthen(stack, state, level, pos, player) : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * One more block at the arm's outer end: the short arm becomes the long one, the long
     * one gets spans past it, and a line that reaches another pole (or another pole's arm)
     * becomes a girder. Also reached from the pole's side.
     */
    ItemInteractionResult lengthen(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        Run run = runAt(level, pos, state.getValue(FACING).getAxis());
        if (run.girder() || !run.poleAtLo() && !run.poleAtHi()) {
            return UtilityPoleBlock.deny(level, pos, player, Lang.component("utility_pole.metal_arm_full"));
        }
        Direction out = run.poleAtLo() ? run.dir() : run.dir().getOpposite();
        BlockPos newPos = run.poleAtLo() ? run.at(run.length()) : run.at(-1);
        if (!level.getBlockState(newPos).canBeReplaced()) {
            return UtilityPoleBlock.deny(level, pos, player, Lang.component("utility_pole.no_room_for_metal_arm"));
        }
        if (run.length() + 1 + armsBeyond(level, newPos, out) > MAX_RUN) {
            return UtilityPoleBlock.deny(level, pos, player, Lang.component("utility_pole.metal_arm_full"));
        }
        if (!level.isClientSide) {
            UtilityPoleBlock.fitted(stack, level, newPos, player);
            level.setBlockAndUpdate(newPos, state.setValue(FACING, out).setValue(PART, Part.SPAN).setValue(HUNG, false));
            settle(level, newPos, out.getAxis());
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The wrench steps the arm's rails round: on top, underneath, both. A girder, or an arm over two blocks long, keeps both. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Run run = runAt(level, pos, state.getValue(FACING).getAxis());
        if (run.girder() || run.length() > 2) {
            if (!level.isClientSide && context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(Lang.component("utility_pole.metal_arm_girder_rails"), true);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide) {
            Style next = state.getValue(STYLE).next();
            for (int i = 0; i < run.length(); i++) {
                BlockState there = level.getBlockState(run.at(i));
                level.setBlock(run.at(i), there.setValue(STYLE, next).setValue(MANUAL, true), Block.UPDATE_ALL);
            }
            settle(level, pos, state.getValue(FACING).getAxis());
            IWrenchable.playRotateSound(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** Sneak-wrench: an arm loses its outermost block; a girder the block clicked, leaving an arm on each pole. */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!level.isClientSide) {
            Direction.Axis axis = state.getValue(FACING).getAxis();
            Run run = runAt(level, pos, axis);
            BlockPos off = run.girder() || !run.poleAtLo() && !run.poleAtHi() ? pos
                    : run.poleAtLo() ? run.at(run.length() - 1) : run.lo();
            level.removeBlock(off, false);
            UtilityPoleBlock.takenOff(new ItemStack(Items.IRON_BARS), level, off, context.getPlayer());
            for (Direction dir : new Direction[]{run.dir(), run.dir().getOpposite()}) {
                BlockPos next = off.relative(dir);
                if (isArm(level.getBlockState(next), axis)) {
                    settle(level, next, axis);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** No loot table: each arm block gives back its Iron Bars. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        drops.add(new ItemStack(Items.IRON_BARS));
        return drops;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(Items.IRON_BARS);
    }
}
