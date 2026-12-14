package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.cee.CeeWireTools;
import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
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

import java.util.List;
import java.util.Map;
import com.cio.createinteroperable.inverter.cee.client.InverterClient;

/**
 * The DC to AC Inverter ({@code cee_inverter}, the artist's {@code dc_to_ac_inverter.json}),
 * a wall box in the Radio Telephone Exchange's shape. Model coordinates are the
 * south-facing model's (back plate on the wall at z 0, front at z 4), turned with
 * {@link CeeTelephoneBlock#rotateY} by {@link #angleFor}.
 *
 * <p>Pins ({@link InverterDevice}): on top the three phases L1 (west), L2 (middle), L3 (east);
 * on the east side the neutral; below, DC&minus; (west), DC+ (east) and between them the
 * thick data pin for a computer's Peripheral Cable. Clicks: the west knob is the frequency
 * knob (hold right-click and scroll, {@link InverterClient}); the east knob is the on/off
 * push button; the rest of the front and sides open the panel. The top and bottom faces, a
 * pin's own box and any click with a wire tool in hand go to Electro Energetics.</p>
 */
public class InverterBlock extends SimpleElectricalDeviceBlock<InverterDevice> implements IBE<InverterBlockEntity>, InverterBlockKind {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    static final AABB FREQ_KNOB = box16(5, 4, 3.5, 7, 6, 4.5);
    static final AABB BUTTON = box16(9, 4, 3.5, 11, 6, 4.5);
    private static final AABB L1_PIN = box16(3, 14, 1, 5, 16, 3);
    private static final AABB L2_PIN = box16(7, 14, 1, 9, 16, 3);
    private static final AABB L3_PIN = box16(11, 14, 1, 13, 16, 3);
    private static final AABB NEUTRAL_PIN = box16(12.5, 11, 1, 14.5, 13, 3);
    private static final AABB DATA_PIN = box16(7, 0, 1, 9, 2, 3);
    private static final AABB NEGATIVE_PIN = box16(4, 0, 1, 5, 1, 2);
    private static final AABB POSITIVE_PIN = box16(11, 0, 1, 12, 1, 2);
    /** A click landing in one of these is always the wire's. */
    private static final AABB[] PINS = {L1_PIN, L2_PIN, L3_PIN, NEUTRAL_PIN, DATA_PIN, NEGATIVE_PIN, POSITIVE_PIN};

    /** What a click on the box does. */
    public enum Zone { NONE, FREQ_KNOB, BUTTON, BODY }

    private static final AABB[] MODEL_BOXES = {
            box16(2, 1, 0, 14, 15, 4),   // back_plate + body_box
            box16(6, 9, 4, 10, 13, 5),   // visor_plate + its frame
            FREQ_KNOB, BUTTON, L1_PIN, L2_PIN, L3_PIN, NEUTRAL_PIN, DATA_PIN, NEGATIVE_PIN, POSITIVE_PIN,
    };

    private static final Vec3 POSITIVE = new Vec3(11.5 / 16, 0.5 / 16, 1.5 / 16);
    private static final Vec3 NEGATIVE = new Vec3(4.5 / 16, 0.5 / 16, 1.5 / 16);
    private static final Vec3 DATA = new Vec3(8.0 / 16, 1.0 / 16, 2.0 / 16);
    private static final Vec3 L1 = new Vec3(4.0 / 16, 15.0 / 16, 2.0 / 16);
    private static final Vec3 L2 = new Vec3(8.0 / 16, 15.0 / 16, 2.0 / 16);
    private static final Vec3 L3 = new Vec3(12.0 / 16, 15.0 / 16, 2.0 / 16);
    private static final Vec3 NEUTRAL = new Vec3(13.5 / 16, 12.0 / 16, 2.0 / 16);

    public InverterBlock(Properties properties) {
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
     * top or bottom face, inside a pin's own box, or with a wire tool in hand. Shared by the
     * block and the frequency knob ({@link InverterClient}).
     */
    @Override
    public double maxPower() {
        return InverterDevice.CIO_MAX_POWER;
    }

    @Override
    public Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!(state.getBlock() instanceof InverterBlock) || hit.getDirection().getAxis() == Direction.Axis.Y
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
        return hits(BUTTON, angle, local) ? Zone.BUTTON : Zone.BODY;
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
    protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                                 Player player, net.minecraft.world.InteractionHand hand,
                                                                 BlockHitResult hit) {
        net.minecraft.world.ItemInteractionResult repaired = ConverterRepair.use(stack, level, pos, player);
        return repaired != null ? repaired : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected java.util.List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return ConverterRepair.burnt(params) ? java.util.List.of() : super.getDrops(state, params);
    }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof InverterBlockEntity be)) {
            return InteractionResult.PASS;
        }
        return switch (zoneAt(state, pos, hitResult, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) {
                    InverterClient.openScreen(pos);
                }
                yield InteractionResult.SUCCESS;
            }
            case BUTTON -> {
                if (!level.isClientSide) {
                    be.setEnabled(!be.isEnabled());
                }
                yield InteractionResult.SUCCESS;
            }
            // Turned while held, by InverterClient; the click itself does nothing.
            case FREQ_KNOB -> InteractionResult.CONSUME;
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.experimental(tooltip);
        InverterTooltips.appendItem(tooltip, "inverter.item.pins", maxPower());
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<InverterDevice> getDevice() {
        return CIODevices.INVERTER.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case InverterDevice.DC_POSITIVE -> Lang.component("inverter.node.dc_positive");
            case InverterDevice.DC_NEGATIVE -> Lang.component("inverter.node.dc_negative");
            case InverterDevice.DATA -> Lang.component("inverter.node.data");
            case InverterDevice.L1 -> Lang.component("inverter.node.phase", 1);
            case InverterDevice.L2 -> Lang.component("inverter.node.phase", 2);
            case InverterDevice.L3 -> Lang.component("inverter.node.phase", 3);
            default -> Lang.component("inverter.node.neutral");
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = angleFor(state);
        return Map.of(
                InverterDevice.DC_POSITIVE, CeeTelephoneBlock.rotateY(POSITIVE, angle),
                InverterDevice.DC_NEGATIVE, CeeTelephoneBlock.rotateY(NEGATIVE, angle),
                InverterDevice.DATA, CeeTelephoneBlock.rotateY(DATA, angle),
                InverterDevice.L1, CeeTelephoneBlock.rotateY(L1, angle),
                InverterDevice.L2, CeeTelephoneBlock.rotateY(L2, angle),
                InverterDevice.L3, CeeTelephoneBlock.rotateY(L3, angle),
                InverterDevice.NEUTRAL, CeeTelephoneBlock.rotateY(NEUTRAL, angle));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 base = switch (id) {
            case InverterDevice.DC_POSITIVE -> POSITIVE;
            case InverterDevice.DC_NEGATIVE -> NEGATIVE;
            case InverterDevice.DATA -> DATA;
            case InverterDevice.L1 -> L1;
            case InverterDevice.L2 -> L2;
            case InverterDevice.L3 -> L3;
            case InverterDevice.NEUTRAL -> NEUTRAL;
            default -> null;
        };
        return base == null ? null : CeeTelephoneBlock.rotateY(base, angleFor(state));
    }

    /** The DC pins are 1 px nubs, the data pin, phases and neutral 2 px: each node's pick box is its pin. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return id == InverterDevice.DC_POSITIVE || id == InverterDevice.DC_NEGATIVE ? 1.0F / 16 : 2.0F / 16;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<InverterBlockEntity> getBlockEntityClass() {
        return InverterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends InverterBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.CEE_INVERTER_BE.get();
    }
}
