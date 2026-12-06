package com.cio.createinteroperable.thermal.aircon.cpg;

import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.modules.PowerGridModule;
import com.cio.createinteroperable.thermal.aircon.DuctHeaters;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.base.ElectricBlock;
import org.patryk3211.powergrid.electricity.base.IDecoratedTerminal;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;
import org.patryk3211.powergrid.electricity.base.terminals.BlockStateTerminalCollection;

import java.util.Map;

/**
 * The Power Grid Duct Heater (see {@link com.cio.createinteroperable.thermal.aircon.DuctHeaterCore}): auxiliary resistive
 * heat on an HVAC unit's supply duct. Its two pins sit where the Aircon Motor's do; left unwired, the unit's motor
 * feeds it, wired to a live line, it is fed independently. Placeholder model: the Reversing Valve's, recoloured.
 */
public class DuctHeaterBlock extends ElectricBlock implements IBE<DuctHeaterBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int POSITIVE_TERMINAL = 0, NEGATIVE_TERMINAL = 1;

    private static final double CHECK_MARGIN = 1;
    private static final TerminalBoundingBox POSITIVE_TERMINAL_BASE = new TerminalBoundingBox(IDecoratedTerminal.POSITIVE,
            13 - CHECK_MARGIN, 0.9 - CHECK_MARGIN, 0 - CHECK_MARGIN, 15 + CHECK_MARGIN, 2.9 + CHECK_MARGIN, 2 + CHECK_MARGIN)
            .withColor(IDecoratedTerminal.RED);
    private static final TerminalBoundingBox NEGATIVE_TERMINAL_BASE = new TerminalBoundingBox(IDecoratedTerminal.NEGATIVE,
            5 - CHECK_MARGIN, 0.9 - CHECK_MARGIN, 0 - CHECK_MARGIN, 7 + CHECK_MARGIN, 2.9 + CHECK_MARGIN, 2 + CHECK_MARGIN)
            .withColor(IDecoratedTerminal.BLUE);

    private static final Map<Direction, VoxelShape> SHAPES = ShapeRotation.forHorizontalFacing(
            new ShapeRotation.Box(0, 0, 1, 16, 16, 15),
            new ShapeRotation.Box(5, 0, 0, 15, 3, 2));

    public DuctHeaterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CIOProperties.AIRCON_HOT, false));
        setTerminalCollection(BlockStateTerminalCollection.builder(this)
                .forAllStates(DuctHeaterBlock::terminalsFor)
                .withShapeMapper(state -> SHAPES.get(state.getValue(FACING)))
                .build());
    }

    private static int clockwiseSteps(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    private static TerminalBoundingBox[] terminalsFor(BlockState state) {
        int angle = clockwiseSteps(state.getValue(FACING)) * 90;
        return new TerminalBoundingBox[] {POSITIVE_TERMINAL_BASE.rotateAroundY(angle), NEGATIVE_TERMINAL_BASE.rotateAroundY(angle)};
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, CIOProperties.AIRCON_HOT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirrorIn) {
        return state.rotate(mirrorIn.getRotation(state.getValue(FACING)));
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!level.isClientSide) {
            level.setBlockAndUpdate(pos, state.setValue(FACING, state.getValue(FACING).getClockWise()));
            ElectricBlock.refreshConnectionEntities(level, pos);
        }
        IWrenchable.playRotateSound(level, pos);
        return InteractionResult.SUCCESS;
    }

    /** Every Power Grid wire: a 5 kW element on 120 V draws over 40 A, more than the light wires carry. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return wireStack.is(ModdedTags.Item.WIRES.tag);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext context,
                                java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        DuctHeaters.itemTooltip(tooltip);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public Class<DuctHeaterBlockEntity> getBlockEntityClass() {
        return DuctHeaterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends DuctHeaterBlockEntity> getBlockEntityType() {
        return PowerGridModule.DUCT_HEATER_BE.get();
    }
}
