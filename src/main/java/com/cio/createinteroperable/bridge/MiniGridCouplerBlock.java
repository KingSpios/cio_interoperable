package com.cio.createinteroperable.bridge;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.client.CIOClientUtil;
import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.modules.BridgeModule;
import com.cio.createinteroperable.powerkit.PowerKitGeometry;
import com.cio.createinteroperable.powerkit.PowerKitSwitch;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.LevelTickAccess;
import org.patryk3211.powergrid.electricity.base.DirectionalElectricBlock;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;
import org.patryk3211.powergrid.electricity.base.terminals.BlockStateTerminalCollection;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Mini Grid Coupler &mdash; the Grid Coupler's small, wall-mounted sibling: the same
 * one-way PG&harr;CEE bridge ({@link InteroperableDevice}, reflected load and all),
 * rated <b>10&nbsp;kW</b>. Past that it runs hot and smokes; held over
 * {@value MiniGridCouplerBlockEntity#POP_WATTS}&nbsp;W it pops and is left
 * {@link #BURNT}: burnt texture, no more transfer, drops nothing.
 *
 * <p>Model: {@code mini_grid_coupler_tier_1.json} (the Improvised Power Kit's
 * body and gauge, back plate at z=0 like every Power Kit), split into
 * {@code block/mini_grid_coupler/*} by {@code build.gradle}. Wall/floor/ceiling
 * mountable like the kits ({@link DirectionalElectricBlock}, 6-way
 * {@code FACING}). The bottom pin pair is the Power Grid side, the top pair the
 * Electro Energetics side &mdash; so the flow indicator pointing up reads
 * "CPG &rarr; CEE" and pointing down "CEE &rarr; CPG".</p>
 *
 * <p>The flip switch under the gauge ({@link PowerKitSwitch.Kind#FLIP_SWITCH},
 * same spot as the Improvised kit's) turns the coupler on and off; the flow
 * slider sits on the indicator's pin (see {@link MiniGridCouplerBlockEntity}).</p>
 */
public class MiniGridCouplerBlock extends DirectionalElectricBlock
        implements IBE<MiniGridCouplerBlockEntity>, ElectricalDeviceBlock<InteroperableDevice> {

    /** Popped from an overload: dead for good. */
    public static final BooleanProperty BURNT = BooleanProperty.create("burnt");

    private static final double NUB_EXPAND = 0.02;

    // PG terminals, NORTH-authored: the copper tips of the bottom pins (bottom_right = +,
    // bottom_left = -). Each pin cube runs y 0..1 but its insulator (y 0.4..1.4) swallows
    // the top of it, so the box is just the tip that shows below, y 0..0.4. PG draws this
    // box as the terminal's outline and hangs the wire from its centre.
    private static final TerminalBoundingBox[] TERMINALS = {
            new TerminalBoundingBox(IDecoratedTerminal.POSITIVE, 9.5, 0, 1.5, 10.5, 0.4, 2.5, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.RED),
            new TerminalBoundingBox(IDecoratedTerminal.NEGATIVE, 5.5, 0, 1.5, 6.5, 0.4, 2.5, NUB_EXPAND)
                    .withColor(IDecoratedTerminal.BLUE),
    };

    // CEE nodes, NORTH-authored: the copper tips of the top pins (top_left = 0, top_right = 1),
    // the part above insulator_top (pins y 14.1..15.1, insulators up to 14.6), 1 px nodes
    // (getNodeSize; CEE's default is 4 px, which drew over the whole insulator).
    private static final Vec3 CEE_NODE_0 = new Vec3(6.0 / 16, 14.85 / 16, 2.0 / 16);
    private static final Vec3 CEE_NODE_1 = new Vec3(10.0 / 16, 14.85 / 16, 2.0 / 16);
    private static final float CEE_NODE_SIZE = 1 / 16f;

    /** NORTH-authored outline, from the model's own elements. */
    static final VoxelShape SHAPE = Shapes.or(
            Block.box(4, 1, 0, 12, 14, 4),            // back plate + body
            Block.box(6.45, 5.4, 2.3, 9.65, 8.6, 4.6), // usage gauge, dial and glass lid
            Block.box(7, 2, 3.5, 9, 4, 4.5),          // flip switch collar
            Block.box(7.5, 2.04, 4, 8.5, 4.11, 5.66), // flip switch lever, both poses
            Block.box(3, 6, 1, 5, 8, 3),              // indicator pin
            Block.box(5, 0.4, 1, 11, 1.4, 3),         // bottom insulators
            Block.box(5, 13.6, 1, 11, 14.6, 3),       // top insulators
            Block.box(5.5, 0, 1.5, 6.5, 1, 2.5),       // PG pins
            Block.box(9.5, 0, 1.5, 10.5, 1, 2.5),
            Block.box(5.5, 14.1, 1.5, 6.5, 15.1, 2.5), // CEE pins
            Block.box(9.5, 14.1, 1.5, 10.5, 15.1, 2.5));

    /**
     * {@link #SHAPE} turned for every mount by {@link PowerKitGeometry#orient}, the blockstate
     * JSON's own rotation. Create's {@code VoxelShaper.forDirectional} (used before 0.1.392)
     * put the floor/ceiling outline on the far side of the cell from the model, so the hitbox
     * missed the body and the slider on the indicator pin could not be clicked.
     */
    private static final PowerKitGeometry.OrientedShape OUTLINE = new PowerKitGeometry.OrientedShape(SHAPE);

    public MiniGridCouplerBlock(Properties properties) {
        super(properties);
        // Not PG's directionalNorthTerminals: its floor/ceiling turn is not the model's, so the
        // nubs stayed put on a ceiling mount. Same build as the Power Kits (DebRectifierBlock).
        setTerminalCollection(BlockStateTerminalCollection.builder(this)
                .forAllStates(state -> BlockStateTerminalCollection.each(TERMINALS, t -> {
                    int x = PowerKitGeometry.modelX(state);
                    return (x != 0 ? t.rotateAroundX(x) : t).rotateAroundY(PowerKitGeometry.modelY(state));
                }))
                .withShapeMapper(OUTLINE::get)
                .build());
        registerDefaultState(defaultBlockState().setValue(PowerKitSwitch.ENABLED, true).setValue(BURNT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PowerKitGeometry.TOP, PowerKitSwitch.ENABLED, BURNT);
    }

    /** Back plate against the clicked surface; on a floor or ceiling it reads upright to the placer ({@link PowerKitGeometry#placed}). */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return PowerKitGeometry.placed(defaultBlockState(), context);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return PowerKitGeometry.rotate(state, rotation);
    }

    /** Accepts every PG wire tier, like the Grid Coupler. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return true;
    }

    /** A right-click on the flip switch turns the coupler on or off; anywhere else falls through to Power Grid. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult result = PowerKitSwitch.tryToggle(PowerKitSwitch.Kind.FLIP_SWITCH, state, level, pos, hit, null);
        return result != InteractionResult.PASS ? result : super.useWithoutItem(state, level, pos, player, hit);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE.get(state);
    }

    /** Fixed by the surface it was placed against, like the Power Kits: the wrench doesn't turn it. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, Component.translatable("block.createinteroperable.mini_grid_coupler.tooltip"));
        CIOTooltips.details(tooltip,
                Component.translatable("block.createinteroperable.mini_grid_coupler.tooltip.detail_1"),
                Component.translatable("block.createinteroperable.mini_grid_coupler.tooltip.detail_2"),
                Component.translatable("block.createinteroperable.mini_grid_coupler.tooltip.detail_3"),
                Component.translatable("block.createinteroperable.mini_grid_coupler.tooltip.detail_4"));
    }

    @Override
    public Class<MiniGridCouplerBlockEntity> getBlockEntityClass() {
        return MiniGridCouplerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends MiniGridCouplerBlockEntity> getBlockEntityType() {
        return BridgeModule.MINI_GRID_COUPLER_BE.get();
    }

    // --- CEE device ---------------------------------------------------

    @Override
    public SimulatedDeviceType<InteroperableDevice> getDevice() {
        return CIODevices.INTEROPERABLE.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(0, PowerKitGeometry.orient(state, CEE_NODE_0), 1, PowerKitGeometry.orient(state, CEE_NODE_1));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case 0 -> PowerKitGeometry.orient(state, CEE_NODE_0);
            case 1 -> PowerKitGeometry.orient(state, CEE_NODE_1);
            default -> null;
        };
    }

    /** The pins are 1 px: CEE's default 4 px node box would swallow the insulators too. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return CEE_NODE_SIZE;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        LevelTickAccess<Block> blockTicks = level.getBlockTicks();
        if (!blockTicks.hasScheduledTick(pos, this))
            level.scheduleTick(pos, this, 1);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        List<Integer> nodes = new ArrayList<>(getNodePositions(level, pos, state).keySet());
        InfrastructureSavedData.load(level).registerOrUpdateNodes(pos, nodes);
        super.tick(state, level, pos, random);
    }
}
