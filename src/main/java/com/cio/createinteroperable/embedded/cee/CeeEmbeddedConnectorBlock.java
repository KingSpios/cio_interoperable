package com.cio.createinteroperable.embedded.cee;

import com.cio.createinteroperable.embedded.EmbeddedConnector;
import com.cio.createinteroperable.embedded.EmbeddedLayout;
import com.george_vi.electroenergetics.content.connector.DoubleConnectorDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * CEE Embedded Connector and Large Embedded Panel: separate pins in a hollow,
 * wall-copying block with a lid (see {@link EmbeddedConnector}); the
 * {@link EmbeddedLayout} says how many and where. Electrically CEE's own
 * {@link DoubleConnectorDevice} like the Mini Double Connector: nodes, not
 * joined, so it never closes a circuit by itself.
 */
public class CeeEmbeddedConnectorBlock extends SimpleElectricalDeviceBlock<DoubleConnectorDevice>
        implements IBE<CeeEmbeddedConnectorBlockEntity> {

    private final EmbeddedLayout layout;
    private final Supplier<SimulatedDeviceType<DoubleConnectorDevice>> device;
    private final Supplier<BlockEntityType<? extends CeeEmbeddedConnectorBlockEntity>> blockEntity;

    public CeeEmbeddedConnectorBlock(Properties properties, EmbeddedLayout layout,
                                     Supplier<SimulatedDeviceType<DoubleConnectorDevice>> device,
                                     Supplier<BlockEntityType<? extends CeeEmbeddedConnectorBlockEntity>> blockEntity) {
        super(properties);
        this.layout = layout;
        this.device = device;
        this.blockEntity = blockEntity;
        registerDefaultState(defaultBlockState().setValue(EmbeddedConnector.FACING, Direction.SOUTH)
                .setValue(EmbeddedConnector.OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(EmbeddedConnector.FACING, EmbeddedConnector.OPEN);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return EmbeddedConnector.placed(defaultBlockState(), context);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return layout.shape(state);
    }

    /** Light stops at the walls ({@link EmbeddedLayout#occlusionShape}), not only at whole blocks. */
    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return layout.occlusionShape(state);
    }

    /** Sky light does not fall through the hollow inside (it would, as a non-full block, down a ceiling box). */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        return EmbeddedConnector.useItemOn(stack, level, pos, player, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return EmbeddedConnector.toggleLid(state, level, pos, player);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        InteractionResult result = EmbeddedConnector.removeMaterial(context);
        return result != null ? result : super.onWrenched(state, context);
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, Entity entity) {
        return EmbeddedConnector.materialAt(level, pos).getSoundType();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(EmbeddedConnector.FACING, rotation.rotate(state.getValue(EmbeddedConnector.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(EmbeddedConnector.FACING, mirror.mirror(state.getValue(EmbeddedConnector.FACING)));
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<DoubleConnectorDevice> getDevice() {
        return device.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(EmbeddedConnector.FACING);
        Map<Integer, Vec3> nodes = new HashMap<>();
        for (int id = 0; id < layout.pinCount(); id++) {
            nodes.put(id, layout.node(id, facing));
        }
        return nodes;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return layout.node(id, state.getValue(EmbeddedConnector.FACING));
    }

    /** Like CEE's double connector: a wire may run from one pin to the other. */
    @Override
    public boolean canSelfConnect(Level level, BlockPos pos, BlockState state, int id1, int id2) {
        return true;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return layout.label(id);
    }

    /** 2 px pins. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 0.125F;
    }

    @Override
    public Class<CeeEmbeddedConnectorBlockEntity> getBlockEntityClass() {
        return CeeEmbeddedConnectorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CeeEmbeddedConnectorBlockEntity> getBlockEntityType() {
        return blockEntity.get();
    }
}
