package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.trafficsignal.client.TrafficSignalClient;
import com.cio.createinteroperable.api.TooltipsApi;

import com.cio.createinteroperable.trafficsignal.SignalLang;
import com.cio.createinteroperable.trafficsignal.CIOSignals;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * The CEE Traffic Signal's lower block, the one the player places: the junction box with its
 * supply pins (+ west side, - east side) and data pin (set into its back), the green lamp and
 * the lower half of the yellow one. Placing it puts {@link TrafficSignalTopBlock} above; either
 * half going takes the other with it. The lamps are driven by redstone (0-5 green, 6-10 yellow,
 * 11-15 red) or by a computer on the data pin (see {@link TrafficSignalBlockEntity}).
 */
public class TrafficSignalBlock extends SimpleElectricalDeviceBlock<TrafficSignalDevice> implements IBE<TrafficSignalBlockEntity> {

    public TrafficSignalBlock(Properties properties) {
        super(properties.lightLevel(state -> !(state.getValue(TrafficSignal.GREEN) || state.getValue(TrafficSignal.YELLOW)) ? 0
                : state.getValue(TrafficSignal.DIM) ? TrafficSignal.DIM_LIGHT : TrafficSignal.LIGHT));
        registerDefaultState(defaultBlockState().setValue(TrafficSignal.FACING, Direction.SOUTH)
                .setValue(TrafficSignal.RED, false).setValue(TrafficSignal.YELLOW, false).setValue(TrafficSignal.GREEN, false)
                .setValue(TrafficSignal.DIM, false).setValue(TrafficSignal.TURN, TrafficSignal.Turn.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TrafficSignal.FACING, TrafficSignal.RED, TrafficSignal.YELLOW, TrafficSignal.GREEN, TrafficSignal.DIM, TrafficSignal.TURN);
    }

    /**
     * Needs the space above for the upper block. Against a wall or a pole's side it turns its back
     * to what was clicked; otherwise its lamps face the player.
     */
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
        level.setBlock(pos.above(), CIOSignals.CEE_TRAFFIC_SIGNAL_TOP.get().defaultBlockState()
                .setValue(TrafficSignal.FACING, state.getValue(TrafficSignal.FACING)), Block.UPDATE_ALL);
    }

    /** Without its upper half (broken, pushed, replaced) the lower half goes too. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction == Direction.UP && !neighbour.is(CIOSignals.CEE_TRAFFIC_SIGNAL_TOP.get())) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TrafficSignal.lowerShape(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(TrafficSignal.FACING, rotation.rotate(state.getValue(TrafficSignal.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(TrafficSignal.FACING, mirror.mirror(state.getValue(TrafficSignal.FACING)));
    }

    /**
     * The wrench turns the head 45 degrees towards the side of the block that was hit (as the
     * player sees it), once each way from its facing: hitting the same side again does nothing,
     * the other side brings it back straight. Sneak-wrench pickup stays with SimpleElectricalDeviceBlock.
     */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        TrafficSignal.Turn turned = turnTowards(state, context.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ()),
                context.getPlayer() == null ? null : context.getPlayer().getLookAngle());
        if (turned == null) {
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(TrafficSignal.TURN, turned), Block.UPDATE_ALL);
            BlockState top = level.getBlockState(pos.above());
            if (top.getBlock() instanceof TrafficSignalTopBlock) {
                level.setBlock(pos.above(), top.setValue(TrafficSignal.TURN, turned), Block.UPDATE_ALL);
            }
            com.simibubi.create.content.equipment.wrench.IWrenchable.playRotateSound(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * The turn one step towards the hit side, or null when already turned that way. {@code hit} is
     * block-local; {@code look} the player's view (null: no player, step right).
     */
    @Nullable
    static TrafficSignal.Turn turnTowards(BlockState state, Vec3 hit, @Nullable Vec3 look) {
        double side = 1;
        if (look != null) {
            Vec3 flat = new Vec3(look.x, 0, look.z);
            if (flat.lengthSqr() > 1.0E-6) {
                flat = flat.normalize();
                Vec3 right = new Vec3(-flat.z, 0, flat.x);
                double along = (hit.x - 0.5) * right.x + (hit.z - 0.5) * right.z;
                side = along < 0 ? -1 : 1;
                Vec3 sideways = right.scale(side);
                TrafficSignal.Turn current = state.getValue(TrafficSignal.TURN);
                TrafficSignal.Turn best = null;
                double bestScore = 1.0E-3;
                for (TrafficSignal.Turn candidate : TrafficSignal.Turn.values()) {
                    if (Math.abs(candidate.ordinal() - current.ordinal()) != 1) {
                        continue;
                    }
                    Vec3 dir = TrafficSignal.lampDirection(TrafficSignal.angleFor(state) + candidate.degrees);
                    Vec3 now = TrafficSignal.lampDirection(TrafficSignal.angleFor(state) + current.degrees);
                    double score = dir.subtract(now).dot(sideways);
                    if (score > bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
                return best;
            }
        }
        TrafficSignal.Turn current = state.getValue(TrafficSignal.TURN);
        return current == TrafficSignal.Turn.RIGHT ? null : TrafficSignal.Turn.values()[current.ordinal() + 1];
    }

    /** An empty hand opens the signal's screen (phases and links); anything in hand is left to the item. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                               net.minecraft.world.phys.BlockHitResult hit) {
        return openScreen(level, pos, player);
    }

    static InteractionResult openScreen(Level level, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        if (!player.getMainHandItem().isEmpty() || !(level.getBlockEntity(pos) instanceof TrafficSignalBlockEntity)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            TrafficSignalClient.openScreen(pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        TooltipsApi.summary(tooltip, SignalLang.component("traffic_signal.item.summary"));
        tooltip.add(SignalLang.component("traffic_signal.item.rating", (int) TrafficSignalDevice.FULL_VOLTS, (int) TrafficSignalDevice.MAX_VOLTS,
                (int) TrafficSignalDevice.BROWN_VOLTS).withStyle(ChatFormatting.GOLD));
        TooltipsApi.details(tooltip, SignalLang.component("traffic_signal.item.redstone"),
                SignalLang.component("traffic_signal.item.pole"), SignalLang.component("traffic_signal.item.controls"));
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<TrafficSignalDevice> getDevice() {
        return CIOSignals.TRAFFIC_SIGNAL_DEVICE.get();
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
                TrafficSignal.POSITIVE, TrafficSignal.orient(state, TrafficSignal.POSITIVE_POS),
                TrafficSignal.NEGATIVE, TrafficSignal.orient(state, TrafficSignal.NEGATIVE_POS),
                TrafficSignal.DATA, TrafficSignal.orient(state, TrafficSignal.DATA_POS));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 base = switch (id) {
            case TrafficSignal.POSITIVE -> TrafficSignal.POSITIVE_POS;
            case TrafficSignal.NEGATIVE -> TrafficSignal.NEGATIVE_POS;
            case TrafficSignal.DATA -> TrafficSignal.DATA_POS;
            default -> null;
        };
        return base == null ? null : TrafficSignal.orient(state, base);
    }

    /** The supply pins are 1 px nubs, the data pin 2 px: each node's pick box is its pin. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return id == TrafficSignal.DATA ? 2.0F / 16 : 1.0F / 16;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<TrafficSignalBlockEntity> getBlockEntityClass() {
        return TrafficSignalBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends TrafficSignalBlockEntity> getBlockEntityType() {
        return CIOSignals.CEE_TRAFFIC_SIGNAL_BE.get();
    }
}
