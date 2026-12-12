package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.cee.CeeWireTools;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.modules.ComputerModule;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import com.cio.createinteroperable.telephone.ccee.client.CommsRelayClient;

/**
 * The Radio Telephone Exchange ({@code comms_relay}, the artist's {@code comms_relay.json}),
 * a wall box. Model coordinates are the south-facing model's (back plate on the wall at z 0,
 * front at z 4), turned with {@link CeeTelephoneBlock#rotateY} by {@link #angleFor}.
 *
 * <p>Nodes ({@link CommsRelayDevice}): on top, the three thick connectors TX (west), data
 * (middle) and RX (east); below, supply negative (west) and positive (east) and the tap
 * (middle). Clicks: the left knob (band start) and the right knob (TX level) turn while
 * right-click is held and the wheel scrolls, as on the addon's Radio Modem
 * ({@link CommsRelayClient}); the rest of the front and sides open the settings screen.
 * The top and bottom faces, a connector's own box and any click with a wire tool in hand go
 * to Electro Energetics, as on the Radio Telephone.</p>
 */
public class CommsRelayBlock extends SimpleElectricalDeviceBlock<CommsRelayDevice> implements IBE<CommsRelayBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    static final AABB FREQ_KNOB = box16(5, 4, 3.5, 7, 6, 4.5);
    static final AABB LEVEL_KNOB = box16(9, 4, 3.5, 11, 6, 4.5);
    private static final AABB TX_PIN = box16(3, 14, 1, 5, 16, 3);
    private static final AABB DATA_PIN = box16(7, 14, 1, 9, 16, 3);
    private static final AABB RX_PIN = box16(11, 14, 1, 13, 16, 3);
    private static final AABB TAP_PIN = box16(7, 0, 1, 9, 2, 3);
    private static final AABB NEGATIVE_PIN = box16(4, 0, 1, 5, 1, 2);
    private static final AABB POSITIVE_PIN = box16(11, 0, 1, 12, 1, 2);
    /** A click landing in one of these is always the wire's. */
    private static final AABB[] PINS = {TX_PIN, DATA_PIN, RX_PIN, TAP_PIN, NEGATIVE_PIN, POSITIVE_PIN};

    /** What a click on the box does. */
    public enum Zone { NONE, FREQ_KNOB, LEVEL_KNOB, BODY }

    private static final AABB[] MODEL_BOXES = {
            box16(2, 1, 0, 14, 15, 4),   // back_plate + body_box
            box16(6, 9, 4, 10, 13, 5),   // visor_plate + its frame
            FREQ_KNOB, LEVEL_KNOB, TX_PIN, DATA_PIN, RX_PIN, TAP_PIN, NEGATIVE_PIN, POSITIVE_PIN,
    };

    private static final Vec3 POSITIVE = new Vec3(11.5 / 16, 0.5 / 16, 1.5 / 16);
    private static final Vec3 NEGATIVE = new Vec3(4.5 / 16, 0.5 / 16, 1.5 / 16);
    private static final Vec3 TAP = new Vec3(8.0 / 16, 1.0 / 16, 2.0 / 16);
    private static final Vec3 DATA = new Vec3(8.0 / 16, 15.0 / 16, 2.0 / 16);
    private static final Vec3 TX = new Vec3(4.0 / 16, 15.0 / 16, 2.0 / 16);
    private static final Vec3 RX = new Vec3(12.0 / 16, 15.0 / 16, 2.0 / 16);

    public CommsRelayBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(BlockStateProperties.POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, BlockStateProperties.POWERED);
    }

    /** The model is drawn facing south: the blockstate's y rotation for each facing. */
    public static int angleFor(BlockState state) {
        return switch (state.getValue(FACING)) {
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> 0;
        };
    }

    private static AABB rotateAABB(AABB box, int angle) {
        Vec3 p1 = CeeTelephoneBlock.rotateY(new Vec3(box.minX, 0, box.minZ), angle);
        Vec3 p2 = CeeTelephoneBlock.rotateY(new Vec3(box.maxX, 0, box.maxZ), angle);
        return new AABB(Math.min(p1.x, p2.x), box.minY, Math.min(p1.z, p2.z),
                Math.max(p1.x, p2.x), box.maxY, Math.max(p1.z, p2.z));
    }

    private static VoxelShape buildShape(int angle) {
        VoxelShape shape = Shapes.empty();
        for (AABB box : MODEL_BOXES) {
            shape = Shapes.or(shape, Shapes.create(rotateAABB(box, angle)));
        }
        return shape;
    }

    private static final VoxelShape[] ROTATED_SHAPES = {buildShape(0), buildShape(90), buildShape(180), buildShape(270)};

    private static boolean hits(AABB base, int angle, Vec3 local) {
        return rotateAABB(base, angle).inflate(1.0e-4).contains(local);
    }

    /**
     * The zone a click lands in, or {@link Zone#NONE} when the click is for wiring: on the
     * top or bottom face (the connectors' faces), inside a connector's own box, or with a
     * wire tool in hand. Shared by the block and the knobs ({@link CommsRelayClient}).
     */
    public static Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!(state.getBlock() instanceof CommsRelayBlock) || hit.getDirection().getAxis() == Direction.Axis.Y
                || CeeWireTools.isWireTool(held)) {
            return Zone.NONE;
        }
        int angle = angleFor(state);
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB pin : PINS) {
            if (hits(pin, angle, local)) {
                return Zone.NONE;
            }
        }
        if (hits(FREQ_KNOB, angle, local)) {
            return Zone.FREQ_KNOB;
        }
        return hits(LEVEL_KNOB, angle, local) ? Zone.LEVEL_KNOB : Zone.BODY;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return ROTATED_SHAPES[angleFor(state) / 90];
    }

    /** Wall-mounted, fixed orientation; sneak-wrench pickup stays with SimpleElectricalDeviceBlock. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof CommsRelayBlockEntity be)) {
            return InteractionResult.PASS;
        }
        return switch (zoneAt(state, pos, hitResult, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) {
                    CommsRelayClient.openScreen(pos);
                }
                yield InteractionResult.SUCCESS;
            }
            // Turned while held, by CommsRelayClient; the click itself does nothing.
            case FREQ_KNOB, LEVEL_KNOB -> InteractionResult.CONSUME;
            default -> InteractionResult.PASS;
        };
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<CommsRelayDevice> getDevice() {
        return ComputerModule.COMMS_RELAY_DEVICE.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case CommsRelayDevice.POSITIVE -> Lang.component("comms_relay.node.positive", com.cio.createinteroperable.grid.GridStandard.mainsRangeText());
            case CommsRelayDevice.NEGATIVE -> Lang.component("comms_relay.node.negative", com.cio.createinteroperable.grid.GridStandard.mainsRangeText());
            case CommsRelayDevice.DATA -> Lang.component("comms_relay.node.data");
            case CommsRelayDevice.TX -> Lang.component("telephone.radio.node.tx");
            case CommsRelayDevice.RX -> Lang.component("telephone.radio.node.rx");
            default -> Lang.component("comms_relay.node.tap");
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = angleFor(state);
        return Map.of(
                CommsRelayDevice.POSITIVE, CeeTelephoneBlock.rotateY(POSITIVE, angle),
                CommsRelayDevice.NEGATIVE, CeeTelephoneBlock.rotateY(NEGATIVE, angle),
                CommsRelayDevice.TAP, CeeTelephoneBlock.rotateY(TAP, angle),
                CommsRelayDevice.DATA, CeeTelephoneBlock.rotateY(DATA, angle),
                CommsRelayDevice.TX, CeeTelephoneBlock.rotateY(TX, angle),
                CommsRelayDevice.RX, CeeTelephoneBlock.rotateY(RX, angle));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 base = switch (id) {
            case CommsRelayDevice.POSITIVE -> POSITIVE;
            case CommsRelayDevice.NEGATIVE -> NEGATIVE;
            case CommsRelayDevice.TAP -> TAP;
            case CommsRelayDevice.DATA -> DATA;
            case CommsRelayDevice.TX -> TX;
            case CommsRelayDevice.RX -> RX;
            default -> null;
        };
        return base == null ? null : CeeTelephoneBlock.rotateY(base, angleFor(state));
    }

    /** The supply pins are 1 px nubs, the tap and the three top connectors 2 px: each node's pick box is its pin. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return id == CommsRelayDevice.POSITIVE || id == CommsRelayDevice.NEGATIVE ? 1.0F / 16 : 2.0F / 16;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<CommsRelayBlockEntity> getBlockEntityClass() {
        return CommsRelayBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CommsRelayBlockEntity> getBlockEntityType() {
        return ComputerModule.COMMS_RELAY_BE.get();
    }

    /** Broken or replaced: lets go of the chunk it may have been keeping loaded. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel server) {
            RadioChunkLoading.hold(server, pos, false);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
