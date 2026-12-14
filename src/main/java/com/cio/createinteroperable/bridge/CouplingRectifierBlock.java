package com.cio.createinteroperable.bridge;

import com.cio.createinteroperable.inverter.cee.ConverterRepair;
import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.inverter.cee.CeeRectifierBlock;
import com.cio.createinteroperable.inverter.cee.CouplingRectifierDevice;
import com.cio.createinteroperable.inverter.cee.InverterTooltips;
import com.cio.createinteroperable.inverter.cee.client.RectifierClient;
import com.cio.createinteroperable.modules.BridgeModule;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.simibubi.create.foundation.block.IBE;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.LevelTickAccess;
import org.patryk3211.powergrid.electricity.base.HorizontalElectricBlock;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The CEE Grid-Coupling Rectifier ({@code cee_coupling_rectifier}): the CEE Rectifier's case,
 * knob, button, visor and panel, with its DC out on <b>Power Grid</b> terminals, so an Electro
 * Energetics three-phase grid feeds a Power Grid DC one directly. A Power Grid block (for the
 * terminals) that is also an Electro Energetics device ({@link CouplingRectifierDevice}, for the
 * three phases), as the Mini Grid Coupler is.
 *
 * <p>Pins, model frame (FACING = NORTH, the front with the visor): L1 / L2 / L3 IN on the top
 * rail where the CEE Rectifier has them (Electro Energetics nodes 3-5); on the bottom rail DC+
 * at x 5 and DC- at x 11 are Power Grid terminals (their pins drawn in Power Grid's insulator
 * colours), the middle pin unwired. The data pin is the case's, not wired to computers here.</p>
 */
public class CouplingRectifierBlock extends HorizontalElectricBlock
        implements IBE<CouplingRectifierBlockEntity>, ElectricalDeviceBlock<CouplingRectifierDevice> {

    private static final double NUB_EXPAND = 0.02;

    /** NORTH-authored: the bottom rail's outer pins (rail x 3..13, y 0..2, z 12..16). */
    private static final TerminalBoundingBox[] TERMINALS = {
            new TerminalBoundingBox(IDecoratedTerminal.POSITIVE, 4, 0, 12, 6, 2, 16, NUB_EXPAND).withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(IDecoratedTerminal.NEGATIVE, 10, 0, 12, 12, 2, 16, NUB_EXPAND).withColor(IDecoratedTerminal.BLUE),
    };
    private static final int[] CEE_NODES = {CouplingRectifierDevice.L1, CouplingRectifierDevice.L2, CouplingRectifierDevice.L3};

    public CouplingRectifierBlock(Properties properties) {
        super(properties);
        BlockState north = defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH);
        setTerminalCollection(HorizontalElectricBlock.horizontalNorthTerminals(this, TERMINALS, CeeRectifierBlock.shape(north)));
        registerDefaultState(north.setValue(BlockStateProperties.POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.POWERED);
    }

    /** Front to the player, as the CEE Rectifier. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return CeeRectifierBlock.shape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return CeeRectifierBlock.shape(state);
    }

    /** Accepts every Power Grid wire tier. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return true;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    /** The case's zones, as the CEE Rectifier's: body opens the panel, the button switches it. */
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
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CouplingRectifierBlockEntity be)) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        return switch (CeeRectifierBlock.zone(state, pos, hit, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) {
                    CatnipServices.PLATFORM.executeOnClientOnly(() -> () -> RectifierClient.openScreen(pos));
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
            default -> super.useWithoutItem(state, level, pos, player, hit);
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.experimental(tooltip);
        CIOTooltips.summary(tooltip, Lang.component("coupling_rectifier.item.short"));
        InverterTooltips.appendRating(tooltip, CouplingRectifierDevice.MAX_POWER);
        CIOTooltips.details(tooltip, Lang.component("coupling_rectifier.item.summary"));
    }

    // --- Create IBE ---------------------------------------------------

    @Override
    public Class<CouplingRectifierBlockEntity> getBlockEntityClass() {
        return CouplingRectifierBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CouplingRectifierBlockEntity> getBlockEntityType() {
        return BridgeModule.COUPLING_RECTIFIER_BE.get();
    }

    // --- Electro Energetics device -------------------------------------

    @Override
    public SimulatedDeviceType<CouplingRectifierDevice> getDevice() {
        return CIODevices.COUPLING_RECTIFIER.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        Map<Integer, Vec3> out = new HashMap<>();
        for (int id : CEE_NODES) {
            out.put(id, getNodePosition(level, pos, state, id));
        }
        return out;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 at = id >= CouplingRectifierDevice.L1 && id <= CouplingRectifierDevice.L3 ? CeeRectifierBlock.nodeInModel(id) : null;
        return at == null ? null : CeeTelephoneBlock.rotateY(at, CeeRectifierBlock.angleFor(state));
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Lang.component("rectifier.node.phase", id - CouplingRectifierDevice.L1 + 1);
    }

    /** Electro Energetics only learns of a Power Grid block's nodes when told: register them on placement. */
    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        LevelTickAccess<Block> blockTicks = level.getBlockTicks();
        if (!blockTicks.hasScheduledTick(pos, this)) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        List<Integer> nodes = new ArrayList<>(getNodePositions(level, pos, state).keySet());
        InfrastructureSavedData.load(level).registerOrUpdateNodes(pos, nodes);
        super.tick(state, level, pos, random);
    }
}
