package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.api.TooltipsApi;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The TPS Signal (Tpsley): a two-digit seven-segment monitor, one block, no pins of its own. Put right above or
 * below a CEE-wired Searchlight or Indicator Signal it pairs with it ({@link TrainSignalBlockEntity#isTpsPaired()}): the
 * signal's lamp then follows the server's TPS, its screen gets the TPS mode, and its supply lights the digits
 * (drawn by {@code client.TrainSignalRenderer} from the signal). Alone it stays dark. Placed against such a signal it
 * takes that signal's facing and turn; the wrench turns the pair together.
 */
public class TpsleyBlock extends Block implements IWrenchable {

    public TpsleyBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TrafficSignal.FACING, Direction.SOUTH)
                .setValue(TrafficSignal.TURN, TrafficSignal.Turn.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TrafficSignal.FACING, TrafficSignal.TURN);
    }

    /** On a pairing signal (or under one) it matches it; against a wall or a pole's side it turns its back to it; otherwise it faces the player. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState signal = pairedSignal(context.getLevel(), context.getClickedPos());
        if (signal != null) {
            return defaultBlockState().setValue(TrafficSignal.FACING, signal.getValue(TrafficSignal.FACING))
                    .setValue(TrafficSignal.TURN, signal.getValue(TrafficSignal.TURN));
        }
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(TrafficSignal.FACING, facing);
    }

    /** Whether {@code block} is a signal head that pairs with this monitor (Searchsley, Topsley). */
    static boolean pairs(Block block) {
        return block instanceof SearchsleyBlock || block instanceof TopsleyBlock;
    }

    /** The pairing signal right below (checked first) or above {@code pos}, or null. */
    @Nullable
    static BlockState pairedSignal(BlockGetter level, BlockPos pos) {
        BlockPos at = pairedSignalPos(level, pos);
        return at == null ? null : level.getBlockState(at);
    }

    @Nullable
    private static BlockPos pairedSignalPos(BlockGetter level, BlockPos pos) {
        if (pairs(level.getBlockState(pos.below()).getBlock())) {
            return pos.below();
        }
        return pairs(level.getBlockState(pos.above()).getBlock()) ? pos.above() : null;
    }

    /** A signal head turned: a monitor right above or below it turns with it. */
    static void turnWith(Level level, BlockPos signalPos, TrafficSignal.Turn turned) {
        for (BlockPos monitor : new BlockPos[]{signalPos.above(), signalPos.below()}) {
            BlockState m = level.getBlockState(monitor);
            if (m.getBlock() instanceof TpsleyBlock) {
                level.setBlock(monitor, m.setValue(TrafficSignal.TURN, turned), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Tpsley.shape(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(TrafficSignal.FACING, rotation.rotate(state.getValue(TrafficSignal.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(TrafficSignal.FACING, mirror.mirror(state.getValue(TrafficSignal.FACING)));
    }

    /** Paired: turns the signal (which turns this monitor with it). Alone: the Traffic Light's 45 degree turn. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockPos signalPos = pairedSignalPos(level, pos);
        if (signalPos != null && context.getPlayer() != null) {
            BlockState signal = level.getBlockState(signalPos);
            return signal.getBlock() instanceof IWrenchable block
                    ? block.onWrenched(signal, retarget(context, pos, signalPos)) : InteractionResult.PASS;
        }
        TrafficSignal.Turn turned = TrafficSignalBlock.turnTowards(state, context.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ()),
                context.getPlayer() == null ? null : context.getPlayer().getLookAngle());
        if (turned == null) {
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(TrafficSignal.TURN, turned), Block.UPDATE_ALL);
            IWrenchable.playRotateSound(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** The same click, moved onto the signal's block (the hit point moves with it, so the side is kept). */
    private static UseOnContext retarget(UseOnContext context, BlockPos from, BlockPos to) {
        BlockHitResult hit = new BlockHitResult(context.getClickLocation().add(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ()),
                context.getClickedFace(), to, context.isInside());
        return new UseOnContext(context.getPlayer(), context.getHand(), hit);
    }

    /** An empty hand opens the paired signal's screen. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos signalPos = pairedSignalPos(level, pos);
        return signalPos == null ? InteractionResult.PASS : FlaresleyBlock.openScreen(level, signalPos, player);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        TooltipsApi.summary(tooltip, SignalLang.component("train_signal.item.summary_tpsley"));
        TooltipsApi.details(tooltip, SignalLang.component("train_signal.item.modes_tpsley"));
    }
}
