package com.cio.createinteroperable.embedded.cpg;

import com.cio.createinteroperable.embedded.EmbeddedConnector;
import com.cio.createinteroperable.embedded.EmbeddedLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;
import org.patryk3211.powergrid.electricity.base.terminals.BlockStateTerminalCollection;
import org.patryk3211.powergrid.electricity.wireconnector.AbstractConnectorBlock;
import org.patryk3211.powergrid.electricity.wireconnector.ConnectorBlockEntity;

import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * CPG Embedded Connector and Large Embedded Panel: separate Power Grid terminals
 * in a hollow, wall-copying block with a lid (see {@link EmbeddedConnector}); the
 * {@link EmbeddedLayout} says how many and where. Electrically the CPG Double
 * Connector: terminals, not joined.
 *
 * <p>Terminal boxes are the pins padded by a pixel: {@link TerminalBoundingBox}'s
 * upper bounds are exclusive, so a box flush with a pin would miss a click on
 * its top (see {@code CIODoubleConnectorBlock}). With the lid shut the pins
 * can't be reached; wires already on them stay.</p>
 */
public class CpgEmbeddedConnectorBlock extends AbstractConnectorBlock {
    /** Pixels a click box reaches beyond its pin: 1, as elsewhere; half that where pins stand 1 px apart. */
    private final double checkMargin;
    private final EmbeddedLayout layout;
    private final IntFunction<Component> names;
    private final Supplier<BlockEntityType<? extends ConnectorBlockEntity>> blockEntity;

    public CpgEmbeddedConnectorBlock(Properties properties, EmbeddedLayout layout, double checkMargin,
                                     IntFunction<Component> names,
                                     Supplier<BlockEntityType<? extends ConnectorBlockEntity>> blockEntity) {
        super(properties);
        this.layout = layout;
        this.checkMargin = checkMargin;
        this.names = names;
        this.blockEntity = blockEntity;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(EmbeddedConnector.OPEN, false));
        // Overwrites the 1-terminal collection AbstractConnectorBlock set up.
        setTerminalCollection(BlockStateTerminalCollection
                .builder(this)
                .forAllStates(this::terminalsFor)
                .withShapeMapper(layout::shape)
                .build());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(EmbeddedConnector.OPEN);
    }

    private TerminalBoundingBox[] terminalsFor(BlockState state) {
        TerminalBoundingBox[] terminals = new TerminalBoundingBox[layout.pinCount()];
        for (int id = 0; id < terminals.length; id++) {
            terminals[id] = terminal(id, state);
        }
        return terminals;
    }

    private TerminalBoundingBox terminal(int id, BlockState state) {
        double[] pin = layout.pin(id, state.getValue(FACING));
        return new TerminalBoundingBox(names.apply(id),
                pin[0] - checkMargin, pin[1] - checkMargin, pin[2] - checkMargin,
                pin[3] + checkMargin, pin[4] + checkMargin, pin[5] + checkMargin);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return EmbeddedConnector.placed(defaultBlockState(), context);
    }

    /** Light stops at the walls ({@link EmbeddedLayout#occlusionShape}), not only at whole blocks. */
    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getOcclusionShape(BlockState state,
                                                                           net.minecraft.world.level.BlockGetter level,
                                                                           BlockPos pos) {
        return layout.occlusionShape(state);
    }

    /** Sky light does not fall through the hollow inside (it would, as a non-full block, down a ceiling box). */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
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

    /** Every Power Grid wire tier, as on the CPG Double Connector. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return wireStack.is(ModdedTags.Item.WIRES.tag);
    }

    @Override
    public BlockEntityType<? extends ConnectorBlockEntity> getBlockEntityType() {
        return blockEntity.get();
    }
}
