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
 * The CEE Inverter ({@code cee_style_inverter}, the artist's {@code cee_style_inverter.json}),
 * built on Electro Energetics' Synchroscope: the same case, rails and visor, the same facing
 * rule (it faces the player who places it; the model is drawn facing north and turned
 * north 0 / east 90 / south 180 / west 270, as the synchroscope's blockstate does) and the
 * synchroscope's own node spacing ({@code CEENodeConfigurations.TRI_POLAR_METERING}: x 5, 8 and
 * 11 px on each 10 px rail, i.e. 1 | 2 | 1 | 2 | 1 | 2 | 1). The same {@link InverterDevice},
 * block entity, panel and peripheral as the CIO Inverter ({@link InverterBlock}), rated 20 kW.
 *
 * <p>Pins, seen from the front (viewer's left = the block's east): top rail L3, L2, L1 (the
 * Synchroscope's own order, so rails wire straight across); bottom rail DC&minus;, ground (the
 * phases' star point), DC+; the data pin on the west side. The knob
 * the artist named {@code west} is the frequency knob, {@code east} the on/off push button.</p>
 */
public class CeeStyleInverterBlock extends SimpleElectricalDeviceBlock<InverterDevice>
        implements IBE<InverterBlockEntity>, InverterBlockKind {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    static final AABB FREQ_KNOB = box16(9, 5, 8.5, 11, 7, 10.5);
    static final AABB BUTTON = box16(5, 5, 8.5, 7, 7, 10.5);
    private static final AABB TOP_RAIL = box16(3, 14, 12, 13, 16, 16);
    private static final AABB BOTTOM_RAIL = box16(3, 0, 12, 13, 2, 16);
    private static final AABB DATA_PIN = box16(1, 7, 11, 2, 11, 15);
    private static final AABB[] PINS = {TOP_RAIL, BOTTOM_RAIL, DATA_PIN};
    private static final AABB[] MODEL_BOXES = {box16(2, 2, 9, 14, 14, 16), TOP_RAIL, BOTTOM_RAIL, DATA_PIN, FREQ_KNOB, BUTTON};

    /** The synchroscope's node positions (TRI_POLAR_METERING, north-facing): x 5, 8, 11 px at y 14 / 2, z 14. */
    private static Vec3 rail(double x, boolean top) {
        return new Vec3(x / 16, top ? 0.875 : 0.125, 0.875);
    }

    /**
     * L1-L3 sit exactly where a Synchroscope's L1-L3 do. CEE's {@code TRI_POLAR_METERING} lists
     * x 5, 8, 11 per rail and labels node {@code id % 3} as L1/L2/L3, so L1 is at x 5. Until
     * 0.1.289 L1 was at x 11: a straight rail-to-rail wire then crossed L1 and L3, reversed the
     * phase sequence on that side and the Synchroscope said it was not wired correctly.
     */
    static final Map<Integer, Vec3> NODES = Map.of(
            InverterDevice.L1, rail(5, true),
            InverterDevice.L2, rail(8, true),
            InverterDevice.L3, rail(11, true),
            InverterDevice.DC_NEGATIVE, rail(11, false),
            InverterDevice.NEUTRAL, rail(8, false),
            InverterDevice.DC_POSITIVE, rail(5, false),
            InverterDevice.DATA, new Vec3(1.0 / 16, 9.0 / 16, 13.0 / 16));

    public CeeStyleInverterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(BlockStateProperties.POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, BlockStateProperties.POWERED);
    }

    /** The model is drawn facing north: the blockstate's y rotation for each facing, as the synchroscope's. */
    public static int angleFor(BlockState state) {
        return switch (state.getValue(FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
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

    @Override
    public double maxPower() {
        return InverterDevice.CEE_STYLE_MAX_POWER;
    }

    /** As the CIO Inverter's: top and bottom faces, the rails, the data pin and wire tools are the wire's. */
    @Override
    public InverterBlock.Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!(state.getBlock() instanceof CeeStyleInverterBlock) || hit.getDirection().getAxis() == Direction.Axis.Y
                || CeeWireTools.isWireTool(held)) {
            return InverterBlock.Zone.NONE;
        }
        int angle = angleFor(state);
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        for (AABB pin : PINS) {
            if (hits(pin, angle, local)) {
                return InverterBlock.Zone.NONE;
            }
        }
        if (hits(FREQ_KNOB, angle, local)) {
            return InverterBlock.Zone.FREQ_KNOB;
        }
        return hits(BUTTON, angle, local) ? InverterBlock.Zone.BUTTON : InverterBlock.Zone.BODY;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return ROTATED_SHAPES[angleFor(state) / 90];
    }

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
            case FREQ_KNOB -> InteractionResult.CONSUME;
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.experimental(tooltip);
        InverterTooltips.appendItem(tooltip, "inverter.item.pins_cee", maxPower());
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<InverterDevice> getDevice() {
        return CIODevices.CEE_STYLE_INVERTER.get();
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
            default -> Lang.component("inverter.node.ground");
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = angleFor(state);
        Map<Integer, Vec3> out = new java.util.HashMap<>();
        NODES.forEach((id, at) -> out.put(id, CeeTelephoneBlock.rotateY(at, angle)));
        return out;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 at = NODES.get(id);
        return at == null ? null : CeeTelephoneBlock.rotateY(at, angleFor(state));
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<InverterBlockEntity> getBlockEntityClass() {
        return InverterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends InverterBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.CEE_STYLE_INVERTER_BE.get();
    }
}
