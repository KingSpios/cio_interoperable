package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.client.TrafficSignalClient;
import com.cio.createinteroperable.api.TooltipsApi;

import com.cio.createinteroperable.trafficsignal.SignalLang;
import com.cio.createinteroperable.trafficsignal.CIOSignals;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * The CEE-wired Train Signal's lower block (Flaresley), the one the player places: the bottom of the
 * back housing with its supply pins (+ west side, - east side) and data pin (set into its back), the
 * lower lens and most of the middle one. Placing it puts {@link FlaresleyTopBlock} above; either half
 * going takes the other with it. Wrench, pole mount, pole feed and power behave as the Traffic Light's;
 * the aspect logic is {@link TrainSignalBlockEntity}'s.
 */
public class FlaresleyBlock extends SimpleElectricalDeviceBlock<TrafficSignalDevice> implements IBE<TrainSignalBlockEntity> {

    public FlaresleyBlock(Properties properties) {
        super(properties.lightLevel(state -> !Flaresley.anyLit(state) ? 0
                : state.getValue(TrafficSignal.DIM) ? TrafficSignal.DIM_LIGHT : TrafficSignal.LIGHT));
        registerDefaultState(defaultBlockState().setValue(TrafficSignal.FACING, Direction.SOUTH)
                .setValue(Flaresley.MIDDLE, Flaresley.Lens.OFF).setValue(Flaresley.LOWER, Flaresley.Lens.OFF)
                .setValue(TrafficSignal.DIM, false).setValue(TrafficSignal.TURN, TrafficSignal.Turn.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TrafficSignal.FACING, Flaresley.MIDDLE, Flaresley.LOWER, TrafficSignal.DIM, TrafficSignal.TURN);
    }

    /** Needs the space above. Against a wall or a pole's side it turns its back to it; otherwise it faces the player. */
    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos above = context.getClickedPos().above();
        Level level = context.getLevel();
        if (above.getY() > level.getMaxBuildHeight() - 1 || !level.getBlockState(above).canBeReplaced(context)) {
            return null;
        }
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(TrafficSignal.FACING, facing);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        level.setBlock(pos.above(), CIOSignals.CEE_FLARESLEY_SIGNAL_TOP.get().defaultBlockState()
                .setValue(TrafficSignal.FACING, state.getValue(TrafficSignal.FACING)), Block.UPDATE_ALL);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction == Direction.UP && !neighbour.is(CIOSignals.CEE_FLARESLEY_SIGNAL_TOP.get())) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Flaresley.lowerShape(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(TrafficSignal.FACING, rotation.rotate(state.getValue(TrafficSignal.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(TrafficSignal.FACING, mirror.mirror(state.getValue(TrafficSignal.FACING)));
    }

    /** The Traffic Light's wrench turn: 45 degrees towards the side hit, once each way. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        TrafficSignal.Turn turned = TrafficSignalBlock.turnTowards(state, context.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ()),
                context.getPlayer() == null ? null : context.getPlayer().getLookAngle());
        if (turned == null) {
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(TrafficSignal.TURN, turned), Block.UPDATE_ALL);
            BlockState top = level.getBlockState(pos.above());
            if (top.getBlock() instanceof FlaresleyTopBlock) {
                level.setBlock(pos.above(), top.setValue(TrafficSignal.TURN, turned), Block.UPDATE_ALL);
            }
            IWrenchable.playRotateSound(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** An empty hand opens the signal's screen (aspects and mode). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return openScreen(level, pos, player);
    }

    static InteractionResult openScreen(Level level, BlockPos pos, Player player) {
        if (!player.getMainHandItem().isEmpty() || !(level.getBlockEntity(pos) instanceof TrainSignalBlockEntity)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            TrafficSignalClient.openFlaresley(pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        TooltipsApi.summary(tooltip, SignalLang.component("train_signal.item.summary"));
        tooltip.add(SignalLang.component("traffic_signal.item.rating", (int) TrafficSignalDevice.FULL_VOLTS, (int) TrafficSignalDevice.MAX_VOLTS,
                (int) TrafficSignalDevice.BROWN_VOLTS).withStyle(ChatFormatting.GOLD));
        TooltipsApi.details(tooltip, SignalLang.component("train_signal.item.modes"),
                SignalLang.component("traffic_signal.item.pole"), SignalLang.component("train_signal.item.controls"));
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<TrafficSignalDevice> getDevice() {
        return CIOSignals.FLARESLEY_SIGNAL_DEVICE.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case TrafficSignal.POSITIVE -> SignalLang.component("traffic_signal.node.positive");
            case TrafficSignal.NEGATIVE -> SignalLang.component("traffic_signal.node.negative");
            default -> SignalLang.component("traffic_signal.node.data");
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(
                TrafficSignal.POSITIVE, Flaresley.orient(state, Flaresley.POSITIVE_POS),
                TrafficSignal.NEGATIVE, Flaresley.orient(state, Flaresley.NEGATIVE_POS),
                TrafficSignal.DATA, Flaresley.orient(state, Flaresley.DATA_POS));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 base = switch (id) {
            case TrafficSignal.POSITIVE -> Flaresley.POSITIVE_POS;
            case TrafficSignal.NEGATIVE -> Flaresley.NEGATIVE_POS;
            case TrafficSignal.DATA -> Flaresley.DATA_POS;
            default -> null;
        };
        return base == null ? null : Flaresley.orient(state, base);
    }

    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return id == TrafficSignal.DATA ? 2.0F / 16 : 1.0F / 16;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<TrainSignalBlockEntity> getBlockEntityClass() {
        return TrainSignalBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends TrainSignalBlockEntity> getBlockEntityType() {
        return CIOSignals.CEE_FLARESLEY_SIGNAL_BE.get();
    }
}
