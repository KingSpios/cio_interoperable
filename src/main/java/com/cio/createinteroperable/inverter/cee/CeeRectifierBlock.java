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
import net.minecraft.ChatFormatting;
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
import com.cio.createinteroperable.inverter.cee.client.RectifierClient;

/**
 * The CEE Rectifier ({@code cee_rectifier}, the artist's {@code cee_rectifier.json}): a
 * duplicate of the CEE Inverter's synchroscope-cased model under its own name (so the two can
 * diverge later), with its one knob repurposed from the frequency knob to the DC output
 * setpoint &mdash; there is no frequency to set on this side, the AC is an input here. Pins, node
 * layout and facing rule are otherwise identical to {@link CeeStyleInverterBlock}: top rail L1,
 * L2, L3 (AC in); bottom rail DC&minus;, ground (the AC star point), DC+ (out); the data pin on
 * the west side.
 */
public class CeeRectifierBlock extends SimpleElectricalDeviceBlock<RectifierDevice> implements IBE<RectifierBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    static final AABB OUTPUT_KNOB = box16(9, 5, 8.5, 11, 7, 10.5);
    static final AABB BUTTON = box16(5, 5, 8.5, 7, 7, 10.5);
    private static final AABB TOP_RAIL = box16(3, 14, 12, 13, 16, 16);
    private static final AABB BOTTOM_RAIL = box16(3, 0, 12, 13, 2, 16);
    private static final AABB DATA_PIN = box16(1, 7, 11, 2, 11, 15);
    private static final AABB[] PINS = {TOP_RAIL, BOTTOM_RAIL, DATA_PIN};
    private static final AABB[] MODEL_BOXES = {box16(2, 2, 9, 14, 14, 16), TOP_RAIL, BOTTOM_RAIL, DATA_PIN, OUTPUT_KNOB, BUTTON};

    /** What a click on the case does. */
    public enum Zone { NONE, KNOB, BUTTON, BODY }

    private static Vec3 rail(double x, boolean top) {
        return new Vec3(x / 16, top ? 0.875 : 0.125, 0.875);
    }

    /** L1-L3 sit where a Synchroscope's L1-L3 do (see {@link CeeStyleInverterBlock#NODES}). */
    private static final Map<Integer, Vec3> NODES = Map.of(
            RectifierDevice.L1, rail(5, true),
            RectifierDevice.L2, rail(8, true),
            RectifierDevice.L3, rail(11, true),
            RectifierDevice.DC_NEGATIVE, rail(11, false),
            RectifierDevice.NEUTRAL, rail(8, false),
            RectifierDevice.DC_POSITIVE, rail(5, false),
            RectifierDevice.DATA, new Vec3(1.0 / 16, 9.0 / 16, 13.0 / 16));

    public CeeRectifierBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(BlockStateProperties.POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, BlockStateProperties.POWERED);
    }

    /** Where node {@code id} sits in the model's frame (FACING = NORTH), or null; shared with the Coupling Rectifier. */
    public static Vec3 nodeInModel(int id) {
        return NODES.get(id);
    }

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

    public double maxPower() {
        return RectifierDevice.CEE_MAX_POWER;
    }

    public Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        return zone(state, pos, hit, held);
    }

    /**
     * What a click on the rectifier case does, for any block in this case with {@link #FACING}
     * (this one and the CEE Grid-Coupling Rectifier): pins and wire tools never reach the knob,
     * button or panel.
     */
    public static Zone zone(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!state.hasProperty(FACING) || hit.getDirection().getAxis() == Direction.Axis.Y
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
        if (hits(OUTPUT_KNOB, angle, local)) {
            return Zone.KNOB;
        }
        return hits(BUTTON, angle, local) ? Zone.BUTTON : Zone.BODY;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shape(state);
    }

    /** The case's outline for {@code state}'s {@link #FACING} (shared with the CEE Grid-Coupling Rectifier). */
    public static VoxelShape shape(BlockState state) {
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
        if (!(level.getBlockEntity(pos) instanceof RectifierState.Host be)) {
            return InteractionResult.PASS;
        }
        return switch (zoneAt(state, pos, hitResult, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) {
                    RectifierClient.openScreen(pos);
                }
                yield InteractionResult.SUCCESS;
            }
            case BUTTON -> {
                if (!level.isClientSide) {
                    be.rectifier().setEnabled(!be.rectifier().isEnabled());
                }
                yield InteractionResult.SUCCESS;
            }
            case KNOB -> InteractionResult.CONSUME;
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.experimental(tooltip);
        CIOTooltips.summary(tooltip, Lang.component("rectifier.item.short"));
        InverterTooltips.appendRating(tooltip, maxPower());
        CIOTooltips.details(tooltip, Lang.component("rectifier.item.summary"));
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<RectifierDevice> getDevice() {
        return CIODevices.RECTIFIER.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case RectifierDevice.DC_POSITIVE -> Lang.component("rectifier.node.dc_positive");
            case RectifierDevice.DC_NEGATIVE -> Lang.component("rectifier.node.dc_negative");
            case RectifierDevice.DATA -> Lang.component("inverter.node.data");
            case RectifierDevice.L1 -> Lang.component("rectifier.node.phase", 1);
            case RectifierDevice.L2 -> Lang.component("rectifier.node.phase", 2);
            case RectifierDevice.L3 -> Lang.component("rectifier.node.phase", 3);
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
    public Class<RectifierBlockEntity> getBlockEntityClass() {
        return RectifierBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends RectifierBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.CEE_RECTIFIER_BE.get();
    }
}
