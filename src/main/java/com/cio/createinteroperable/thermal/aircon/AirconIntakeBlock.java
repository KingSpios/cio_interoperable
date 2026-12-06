package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.ShapeRotation;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;
import com.cio.createinteroperable.thermal.aircon.client.AirconMotorClient;

/**
 * The AC Heating Inverter (block id {@code aircon_intake}, once the Hot Air Intake): an extension of the Aircon Motor
 * that gives the line a heating element. Up to {@link AirconLine#MAX_INVERTERS} go in a row on the east side (model
 * frame) of the line's motors, facing the same way; wrench any of them to assemble ({@link AirconLine}). It has no
 * electrical side: the lead motor feeds its element. Its east face is the line's east port when it ends the line.
 * Authored at FACING=NORTH like the motor. {@link #HOT} colours its tab: the air at its east face.
 */
public class AirconIntakeBlock extends Block implements IBE<AirconIntakeBlockEntity>, IWrenchable {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty ASSEMBLED = CIOProperties.AIRCON_ASSEMBLED;
    public static final BooleanProperty HOT = CIOProperties.AIRCON_HOT;

    private static final Map<Direction, VoxelShape> SHAPES = ShapeRotation.forHorizontalFacing(
            new ShapeRotation.Box(0, 0, 1, 16, 16, 15));

    public AirconIntakeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ASSEMBLED, false).setValue(HOT, true)
                .setValue(CIOProperties.AIRCON_STACKED, false).setValue(CIOProperties.AIRCON_FINISH, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, ASSEMBLED, HOT, CIOProperties.AIRCON_STACKED, CIOProperties.AIRCON_FINISH);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // Same as the motors (fan side toward the placing player), so a placed inverter lines up with them.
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
        AirconLine.Result line = AirconLine.tryAssemble(level, pos);
        if (line == AirconLine.Result.ASSEMBLED) {
            IWrenchable.playRotateSound(level, pos);
            return InteractionResult.SUCCESS;
        }
        if (line == AirconLine.Result.TOO_LONG || line == AirconLine.Result.TOO_TALL) {
            AirconLine.tellTooBig(context, line);
            return InteractionResult.SUCCESS;
        }
        if (state.getValue(ASSEMBLED) || line == AirconLine.Result.UNCHANGED) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            level.setBlockAndUpdate(pos, state.setValue(FACING, state.getValue(FACING).getClockWise()));
        }
        IWrenchable.playRotateSound(level, pos);
        return InteractionResult.SUCCESS;
    }

    /** An empty hand opens the line's panel (its lead motor's). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            AirconMotorClient.openScreen(pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** Comes off the line when the block on its west side (a motor or an inverter of the line) goes. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return super.updateShape(AirconLine.onNeighbourChanged(state, direction, neighbor), direction, neighbor, level, pos, neighborPos);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, Lang.component("aircon.valve.item.short"));
        CIOTooltips.details(tooltip,
                Lang.component("aircon.valve.item.how"),
                Lang.component("aircon.valve.item.line", AirconLine.MAX_INVERTERS),
                Lang.component("aircon.valve.item.stack", AirconLine.MAX_LAYERS),
                Lang.component("aircon.valve.item.cop", cop(10), cop(0), cop(-10), cop(-20)),
                Lang.component("aircon.valve.item.cold"));
    }

    /** A Premium unit's heating COP at {@code outsideC}, one decimal. */
    private static String cop(int outsideC) {
        return String.format("%.1f", HeatPump.copHeating(3, outsideC));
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
    public Class<AirconIntakeBlockEntity> getBlockEntityClass() {
        return AirconIntakeBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends AirconIntakeBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.AIRCON_INTAKE.get();
    }
}
