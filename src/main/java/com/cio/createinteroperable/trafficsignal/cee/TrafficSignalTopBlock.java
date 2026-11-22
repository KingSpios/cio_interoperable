package com.cio.createinteroperable.trafficsignal.cee;

import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The CEE Traffic Signal's upper block: the red lamp, the top of the yellow one and the pole's
 * cap. No item, no drops, no wiring; {@link TrafficSignalBlock} places it and keeps its
 * {@code red}/{@code yellow} properties in step. Breaking it breaks the lower block, which drops
 * the signal.
 */
public class TrafficSignalTopBlock extends Block implements com.simibubi.create.content.equipment.wrench.IWrenchable {

    public TrafficSignalTopBlock(Properties properties) {
        super(properties.lightLevel(state -> !(state.getValue(TrafficSignal.RED) || state.getValue(TrafficSignal.YELLOW)) ? 0
                : state.getValue(TrafficSignal.DIM) ? TrafficSignal.DIM_LIGHT : TrafficSignal.LIGHT));
        registerDefaultState(defaultBlockState().setValue(TrafficSignal.FACING, Direction.SOUTH)
                .setValue(TrafficSignal.RED, false).setValue(TrafficSignal.YELLOW, false).setValue(TrafficSignal.DIM, false)
                .setValue(TrafficSignal.TURN, TrafficSignal.Turn.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TrafficSignal.FACING, TrafficSignal.RED, TrafficSignal.YELLOW, TrafficSignal.DIM, TrafficSignal.TURN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TrafficSignal.upperShape(state);
    }

    /** Without the lower block under it, it goes. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction == Direction.DOWN && !neighbour.is(ElectroEnergeticsModule.CEE_TRAFFIC_SIGNAL.get())) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(ElectroEnergeticsModule.CEE_TRAFFIC_SIGNAL.get());
    }

    /**
     * Breaking the top breaks the lower block the way the player would have: Electro Energetics
     * hands back the wires on it, and in survival the signal drops.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos below = pos.below();
        BlockState lower = level.getBlockState(below);
        if (!level.isClientSide && lower.getBlock() instanceof TrafficSignalBlock signal) {
            signal.removeWiresByPlayer(player, level, below);
            level.destroyBlock(below, !player.isCreative(), player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** The wrench works on the whole signal: turning it, or (sneaking) picking it up, both through the lower block. */
    @Override
    public net.minecraft.world.InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        BlockPos below = context.getClickedPos().below();
        BlockState lower = context.getLevel().getBlockState(below);
        if (!(lower.getBlock() instanceof TrafficSignalBlock signal) || context.getPlayer() == null) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        return signal.onWrenched(lower, lowerContext(context, below));
    }

    @Override
    public net.minecraft.world.InteractionResult onSneakWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        BlockPos below = context.getClickedPos().below();
        BlockState lower = context.getLevel().getBlockState(below);
        if (!(lower.getBlock() instanceof TrafficSignalBlock signal) || context.getPlayer() == null) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        return signal.onSneakWrenched(lower, lowerContext(context, below));
    }

    /** The same click, aimed at the lower block (the hit point moves down with it, so the side is kept). */
    static net.minecraft.world.item.context.UseOnContext lowerContext(net.minecraft.world.item.context.UseOnContext context, BlockPos below) {
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                context.getClickLocation().subtract(0, 1, 0), context.getClickedFace(), below, context.isInside());
        return new net.minecraft.world.item.context.UseOnContext(context.getPlayer(), context.getHand(), hit);
    }

    /** An empty hand opens the signal's screen. */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                                   net.minecraft.world.phys.BlockHitResult hit) {
        return TrafficSignalBlock.openScreen(level, pos.below(), player);
    }

    /** Pick-block gives the signal itself. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ElectroEnergeticsModule.CEE_TRAFFIC_SIGNAL_ITEM.get());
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
