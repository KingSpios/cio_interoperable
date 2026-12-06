package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.cee.CeeWireTools;
import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.modules.ComputerModule;
import com.cio.createinteroperable.powerkit.PowerKitPaint;
import com.cio.createinteroperable.telephone.TelephoneLabels;
import com.cio.createinteroperable.telephone.TelephoneRedstone;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.server.level.ServerLevel;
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

/**
 * The Radio Telephone ({@code radio_telephone}, the artist's {@code radio_telephone.json}):
 * a CEE telephone with a radio. Model coordinates are the north-facing model's, turned
 * with the phone like the CEE Telephone's ({@link CeeTelephoneBlock#rotateY}).
 *
 * <p>Nodes ({@link RadioTelephoneDevice}): 0 / 1 supply +/- (12&ndash;240 V) on top at
 * the back, 2 data (top centre, inside the top rail), 6 TX antenna (top front left),
 * 7 RX antenna (top front right), and below, 3 / 4 call feed +/- and 5 call breaker,
 * as on the CEE Telephone. Clicks: handset = lift / answer / hang up, dial plate =
 * dial screen, visor plates = settings (with the frequency); holding right-click on the
 * frequency dial and scrolling turns it like the Radio Modem's knob ({@link RadioKnobClient}).
 * Those zones never take a click meant for wiring ({@link #zoneAt}): the top face, a nub's
 * own box, and any click with a wire tool in hand all go to Electro Energetics.
 * A dye repaints the body ({@link PowerKitPaint#COLOR}); the visor glows while powered.</p>
 */
public class RadioTelephoneBlock extends SimpleElectricalDeviceBlock<RadioTelephoneDevice> implements IBE<RadioTelephoneBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    private static final AABB HANDSET = box16(3.4, 7, 13, 5.4, 12, 15);
    private static final AABB DIAL_PLATE = box16(6.5, 2.1, 11.8, 9.5, 6, 13.8);
    private static final AABB VISOR = box16(5.9, 6.9, 11.8, 10.1, 13.1, 12.8);
    private static final AABB FREQ_DIAL = box16(10.5, 11, 13, 11.5, 14, 15);

    /**
     * The nubs' own 1 px boxes (the axis-aligned bounds of the model's nubs, the same size
     * as the node's pick box): a click landing in one is always the wire's.
     */
    private static final AABB[] NUBS = {
            box16(5.5, 13.9, 14.5, 6.5, 14.9, 15.5),  // power_positive
            box16(9.5, 13.9, 14.6, 10.5, 14.9, 15.6), // power_negative
            box16(7.5, 13.9, 14.5, 8.5, 14.9, 15.5),  // pulse_data_pin
            box16(5.5, 13.9, 12.9, 6.5, 14.9, 13.9),  // pulse_sender_tap_above_tx
            box16(9.5, 13.9, 13, 10.5, 14.9, 14),     // pulse_sender_tap_above_rx
            box16(6, 1, 14, 7, 2, 15),                // outlet_positive
            box16(9, 1, 14, 10, 2, 15),               // outlet_negative
            box16(7.5, 0.9, 14.6, 8.5, 1.9, 15.6),    // pulse_sender_tap_below
    };

    /** What a click on the phone does. */
    public enum Zone { NONE, HANDSET, DIAL_PLATE, VISOR, FREQ_DIAL }

    private static final AABB[] MODEL_BOXES = {
            box16(5, 2, 12, 11, 14, 16),            // body_box + body_box_back
            HANDSET,                                // phone_part_handle + phone_part x2 + hook
            box16(10.5, 4, 14, 11.5, 7, 15),        // auto_lever
            DIAL_PLATE,                             // dial_plate (the numpad)
            VISOR,                                  // both info plates and their lids
            FREQ_DIAL,                              // freq_dial + freq_pointer
            box16(5.5, 13.9, 12.9, 6.5, 14.9, 13.9), // TX pin
            box16(9.5, 13.9, 13, 10.5, 14.9, 14),   // RX pin
            box16(5.5, 13.9, 14.5, 6.5, 14.9, 15.5), // power_positive
            box16(9.5, 13.9, 14.6, 10.5, 14.9, 15.6), // power_negative
            box16(6, 1, 14, 10, 2, 15.6),           // outlet_positive / outlet_negative / pulse_sender_tap_below
    };

    private static final Vec3 POSITIVE = new Vec3(6.0 / 16, 14.4 / 16, 15.0 / 16);
    private static final Vec3 NEGATIVE = new Vec3(10.0 / 16, 14.4 / 16, 15.1 / 16);
    private static final Vec3 DATA = new Vec3(8.0 / 16, 14.4 / 16, 15.0 / 16);
    private static final Vec3 FEED_POSITIVE = new Vec3(6.5 / 16, 1.5 / 16, 14.5 / 16);
    private static final Vec3 FEED_NEGATIVE = new Vec3(9.5 / 16, 1.5 / 16, 14.5 / 16);
    private static final Vec3 BREAKER = new Vec3(8.0 / 16, 1.4 / 16, 15.1 / 16);
    private static final Vec3 TX = new Vec3(6.0 / 16, 14.4 / 16, 13.4 / 16);
    private static final Vec3 RX = new Vec3(10.0 / 16, 14.4 / 16, 13.5 / 16);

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

    public RadioTelephoneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(PowerKitPaint.COLOR, PowerKitPaint.Color.FACTORY)
                .setValue(BlockStateProperties.POWERED, false)
                .setValue(CIOProperties.CALL_ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, PowerKitPaint.COLOR, BlockStateProperties.POWERED, CIOProperties.CALL_ACTIVE);
    }

    private static boolean hits(AABB base, int angle, Vec3 local) {
        // Only a hair of margin: a dead-on hit lands on the box's own (exclusive) far edge.
        // No more than that, or a zone reaches over the nubs next to it.
        return rotateAABB(base, angle).inflate(1.0e-4).contains(local);
    }

    /**
     * The zone a click lands in, or {@link Zone#NONE} when the click is for wiring: on the
     * top face (the nubs' face), inside a nub's own box, or with a wire tool in hand.
     * Shared by the block and the frequency knob ({@link RadioKnobClient}).
     */
    public static Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!(state.getBlock() instanceof RadioTelephoneBlock) || hit.getDirection() == Direction.UP || CeeWireTools.isWireTool(held)) {
            return Zone.NONE;
        }
        int angle = CeeTelephoneBlock.angleFor(state);
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB nub : NUBS) {
            if (hits(nub, angle, local)) {
                return Zone.NONE;
            }
        }
        if (hits(HANDSET, angle, local)) {
            return Zone.HANDSET;
        }
        if (hits(DIAL_PLATE, angle, local)) {
            return Zone.DIAL_PLATE;
        }
        if (hits(VISOR, angle, local)) {
            return Zone.VISOR;
        }
        return hits(FREQ_DIAL, angle, local) ? Zone.FREQ_DIAL : Zone.NONE;
    }

    // --- Redstone output while on an answered call (see TelephoneRedstone) ---

    @Override
    protected boolean isSignalSource(BlockState state) {
        return TelephoneRedstone.isActive(state);
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return TelephoneRedstone.weakSignal(state);
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return TelephoneRedstone.directSignal(state, direction, FACING);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        TelephoneRedstone.onRemoved(level, pos, state, newState, movedByPiston, FACING);
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server) {
            RadioChunkLoading.hold(server, pos, false);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return ROTATED_SHAPES[CeeTelephoneBlock.angleFor(state) / 90];
    }

    /** Wall-mounted, fixed orientation, as the CEE Telephone; sneak-wrench pickup stays with SimpleElectricalDeviceBlock. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof RadioTelephoneBlockEntity be)) {
            return InteractionResult.PASS;
        }
        Zone zone = zoneAt(state, pos, hitResult, player.getMainHandItem());
        if (zone == Zone.HANDSET) {
            AllSoundEvents.DESK_BELL_USE.play(level, player, pos);
            if (!be.isBusy() && (be.isDialingOwnNumber() || be.isDialingBusyNumber())) {
                AllSoundEvents.DENY.play(level, player, pos);
                if (level.isClientSide) {
                    spawnDenySmoke(level, pos);
                }
            }
            return be.onHandsetUsed(player);
        }
        return switch (zone) {
            case DIAL_PLATE -> be.onFrontUsed(player);
            case VISOR -> be.onSettingsUsed(player);
            // Turned while held, by RadioKnobClient; the click itself does nothing.
            case FREQ_DIAL -> InteractionResult.CONSUME;
            // The top face and the nubs are the wire's.
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hitResult) {
        if (hand == InteractionHand.MAIN_HAND) {
            ItemInteractionResult dyed = PowerKitPaint.tryDye(stack, state, level, pos, player);
            if (dyed != null) {
                return dyed;
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private static void spawnDenySmoke(Level level, BlockPos pos) {
        for (int i = 0; i < 6; i++) {
            double x = pos.getX() + 0.5 + (level.random.nextDouble() - 0.5) * 0.4;
            double y = pos.getY() + 0.4 + level.random.nextDouble() * 0.3;
            double z = pos.getZ() + 0.5 + (level.random.nextDouble() - 0.5) * 0.4;
            level.addParticle(ParticleTypes.WHITE_SMOKE, x, y, z, 0, 0.01, 0);
        }
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<RadioTelephoneDevice> getDevice() {
        return ComputerModule.RADIO_TELEPHONE_DEVICE.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case RadioTelephoneDevice.POSITIVE -> Lang.component("telephone.radio.node.positive", com.cio.createinteroperable.grid.GridStandard.mainsRangeText());
            case RadioTelephoneDevice.NEGATIVE -> Lang.component("telephone.radio.node.negative", com.cio.createinteroperable.grid.GridStandard.mainsRangeText());
            case RadioTelephoneDevice.DATA -> Lang.component("telephone.radio.node.data");
            case RadioTelephoneDevice.TX -> Lang.component("telephone.radio.node.tx");
            case RadioTelephoneDevice.RX -> Lang.component("telephone.radio.node.rx");
            default -> TelephoneLabels.ceeNode(id);
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = CeeTelephoneBlock.angleFor(state);
        return Map.of(
                RadioTelephoneDevice.POSITIVE, CeeTelephoneBlock.rotateY(POSITIVE, angle),
                RadioTelephoneDevice.NEGATIVE, CeeTelephoneBlock.rotateY(NEGATIVE, angle),
                RadioTelephoneDevice.DATA, CeeTelephoneBlock.rotateY(DATA, angle),
                RadioTelephoneDevice.FEED_POSITIVE, CeeTelephoneBlock.rotateY(FEED_POSITIVE, angle),
                RadioTelephoneDevice.FEED_NEGATIVE, CeeTelephoneBlock.rotateY(FEED_NEGATIVE, angle),
                RadioTelephoneDevice.BREAKER, CeeTelephoneBlock.rotateY(BREAKER, angle),
                RadioTelephoneDevice.TX, CeeTelephoneBlock.rotateY(TX, angle),
                RadioTelephoneDevice.RX, CeeTelephoneBlock.rotateY(RX, angle));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 base = switch (id) {
            case RadioTelephoneDevice.POSITIVE -> POSITIVE;
            case RadioTelephoneDevice.NEGATIVE -> NEGATIVE;
            case RadioTelephoneDevice.DATA -> DATA;
            case RadioTelephoneDevice.FEED_POSITIVE -> FEED_POSITIVE;
            case RadioTelephoneDevice.FEED_NEGATIVE -> FEED_NEGATIVE;
            case RadioTelephoneDevice.BREAKER -> BREAKER;
            case RadioTelephoneDevice.TX -> TX;
            case RadioTelephoneDevice.RX -> RX;
            default -> null;
        };
        return base == null ? null : CeeTelephoneBlock.rotateY(base, CeeTelephoneBlock.angleFor(state));
    }

    /** Every node is a 1 px nub: a 1 px pick box, as on the other phones. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 1.0F / 16;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<RadioTelephoneBlockEntity> getBlockEntityClass() {
        return RadioTelephoneBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends RadioTelephoneBlockEntity> getBlockEntityType() {
        return ComputerModule.RADIO_TELEPHONE_BE.get();
    }
}
