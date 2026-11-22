package com.cio.createinteroperable.trafficsignal.cee;

import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The CEE-wired Train Signal's upper block: the top and upper lenses (the middle one is the lower block's) and the
 * head's top (its model reaches 4 px above this block, decoration only). No item, no drops, no wiring;
 * {@link FlaresleyBlock} places it and keeps its lens properties in step. Breaking or wrenching it acts
 * on the lower block, as the Traffic Light's top does.
 */
public class FlaresleyTopBlock extends Block implements IWrenchable {

    public FlaresleyTopBlock(Properties properties) {
        super(properties.lightLevel(state -> !Flaresley.anyLit(state) ? 0
                : state.getValue(TrafficSignal.DIM) ? TrafficSignal.DIM_LIGHT : TrafficSignal.LIGHT));
        registerDefaultState(defaultBlockState().setValue(TrafficSignal.FACING, Direction.SOUTH)
                .setValue(Flaresley.TOP, Flaresley.Lens.OFF).setValue(Flaresley.UPPER, Flaresley.Lens.OFF)
                .setValue(TrafficSignal.DIM, false).setValue(TrafficSignal.TURN, TrafficSignal.Turn.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TrafficSignal.FACING, Flaresley.TOP, Flaresley.UPPER, TrafficSignal.DIM, TrafficSignal.TURN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Flaresley.upperShape(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction == Direction.DOWN && !neighbour.is(ElectroEnergeticsModule.CEE_FLARESLEY_SIGNAL.get())) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(ElectroEnergeticsModule.CEE_FLARESLEY_SIGNAL.get());
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos below = pos.below();
        BlockState lower = level.getBlockState(below);
        if (!level.isClientSide && lower.getBlock() instanceof FlaresleyBlock signal) {
            signal.removeWiresByPlayer(player, level, below);
            level.destroyBlock(below, !player.isCreative(), player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        BlockPos below = context.getClickedPos().below();
        BlockState lower = context.getLevel().getBlockState(below);
        if (!(lower.getBlock() instanceof FlaresleyBlock signal) || context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        return signal.onWrenched(lower, TrafficSignalTopBlock.lowerContext(context, below));
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        BlockPos below = context.getClickedPos().below();
        BlockState lower = context.getLevel().getBlockState(below);
        if (!(lower.getBlock() instanceof FlaresleyBlock signal) || context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        return signal.onSneakWrenched(lower, TrafficSignalTopBlock.lowerContext(context, below));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return FlaresleyBlock.openScreen(level, pos.below(), player);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ElectroEnergeticsModule.CEE_FLARESLEY_SIGNAL_ITEM.get());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(TrafficSignal.FACING, rotation.rotate(state.getValue(TrafficSignal.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(TrafficSignal.FACING, mirror.mirror(state.getValue(TrafficSignal.FACING)));
    }
}
