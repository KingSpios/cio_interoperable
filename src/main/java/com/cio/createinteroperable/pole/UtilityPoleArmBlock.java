package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.Lang;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * The extended arm of a Utility Pole's pole mount: its own block in the space
 * beside the TOP, so its pins are wire nodes of a block of their own instead
 * of reaching out of the pole's. A wooden fence on a pole mount places it
 * (bare); each connector on it adds a pin, nearest the pole first, up to
 * {@link #MAX_PINS} (four on the whole arm with the pole mount's own). No item
 * and no creative-tab entry: it only ever comes from a pole, and falls with it.
 * Its model wears the wood of the TOP it hangs from, so it needs no block
 * entity of its own for that (the Power Grid arm has one only for its wiring).
 * The grid-neutral half, like {@link UtilityPoleBlock}.
 */
public abstract class UtilityPoleArmBlock extends Block implements IWrenchable {
    /** Points away from the pole it extends. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int MAX_PINS = 3;
    public static final IntegerProperty PINS = IntegerProperty.create("pins", 0, MAX_PINS);

    protected UtilityPoleArmBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.EAST).setValue(PINS, 0));
    }

    // --- Grid hooks ---------------------------------------------------

    protected abstract boolean isConnector(ItemStack stack);

    protected abstract ItemStack connectorItem();

    protected abstract void syncNodes(ServerLevel level, BlockPos pos, BlockState state);

    // --- State --------------------------------------------------------

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PINS);
    }

    /** Whether {@code state} is an arm extending a pole mount on the pole's {@code side}. */
    public static boolean extendsFrom(BlockState state, Direction side) {
        return state.getBlock() instanceof UtilityPoleArmBlock && state.getValue(FACING) == side;
    }

    /** Held up by a TOP with a pole mount on this side. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos polePos = pos.relative(facing.getOpposite());
        BlockState pole = level.getBlockState(polePos);
        return pole.getBlock() instanceof UtilityPoleBlock
                && pole.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.TOP
                && UtilityPoleBlock.layoutAt(level, polePos).hasPoleMount(facing);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return direction == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide) {
            PoleChanges.bump();
            if (!level.getBlockTicks().hasScheduledTick(pos, this)) {
                level.scheduleTick(pos, this, 1);
            }
        }
    }

    /** A removed arm changes the circuit: the CEE pole devices re-read the world ({@link PoleChanges}). */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide) {
            PoleChanges.bump();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        syncNodes(level, pos, state);
        // The wire nodes may have changed: the CEE pole devices re-read ({@link PoleChanges}).
        PoleChanges.bump();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return UtilityPoleShapes.arm(state.getValue(FACING), state.getValue(PINS));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    // --- Pins ---------------------------------------------------------

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (isConnector(stack)) {
            return addPin(stack, state, level, pos, player);
        }
        if (UtilityPoleBlock.isAnyConnector(stack)) {
            return UtilityPoleBlock.deny(level, pos, player, Lang.component("utility_pole.wrong_connector", connectorItem().getHoverName()));
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** One more pin, from the pole outwards. Also reached by a connector on the pole mount itself. */
    ItemInteractionResult addPin(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        int pins = state.getValue(PINS);
        if (pins >= MAX_PINS) {
            return UtilityPoleBlock.deny(level, pos, player, Lang.component("utility_pole.arm_full"));
        }
        if (!level.isClientSide) {
            UtilityPoleBlock.fitted(stack, level, pos, player);
            level.setBlockAndUpdate(pos, state.setValue(PINS, pins + 1));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The outermost pin comes off; a bare arm comes off itself, giving back the fence. */
    InteractionResult takeOffLast(BlockState state, Level level, BlockPos pos, Player player) {
        if (!level.isClientSide) {
            int pins = state.getValue(PINS);
            if (pins > 0) {
                level.setBlockAndUpdate(pos, state.setValue(PINS, pins - 1));
                UtilityPoleBlock.takenOff(connectorItem(), level, pos, player);
            } else {
                level.removeBlock(pos, false);
                UtilityPoleBlock.takenOff(new ItemStack(Items.OAK_FENCE), level, pos, player);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return takeOffLast(state, context.getLevel(), context.getClickedPos(), context.getPlayer());
    }

    /** No loot table: the arm gives back the fence it was made from and its connectors. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        drops.add(new ItemStack(Items.OAK_FENCE));
        if (state.getValue(PINS) > 0) {
            drops.add(connectorItem().copyWithCount(state.getValue(PINS)));
        }
        return drops;
    }

    /** Pick-block gives the pole it belongs to. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(level.getBlockState(pos.relative(state.getValue(FACING).getOpposite())).getBlock());
    }
}
