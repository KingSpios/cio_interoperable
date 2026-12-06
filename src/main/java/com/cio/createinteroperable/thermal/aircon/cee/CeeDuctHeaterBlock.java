package com.cio.createinteroperable.thermal.aircon.cee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import com.cio.createinteroperable.thermal.aircon.DuctHeaters;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;

/**
 * The Electro Energetics Duct Heater (see {@link com.cio.createinteroperable.thermal.aircon.DuctHeaterCore}): two CEE nodes
 * where the CEE Aircon Motor's power pins are. Left unwired, the HVAC unit's motor feeds it; wired to a live line, it
 * is fed independently through {@link AirconCeeDevice}.
 */
public class CeeDuctHeaterBlock extends SimpleElectricalDeviceBlock<AirconCeeDevice> implements IBE<CeeDuctHeaterBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** NORTH-authored node centres, the CEE Aircon Motor's power pins (0 positive, 1 negative). */
    private static final Map<Integer, Vec3> NODES = Map.of(
            0, new Vec3(14.0 / 16, 1.9 / 16, 1.0 / 16),
            1, new Vec3(6.0 / 16, 1.9 / 16, 1.0 / 16));

    private static final Map<Direction, VoxelShape> SHAPES = ShapeRotation.forHorizontalFacing(
            new ShapeRotation.Box(0, 0, 1, 16, 16, 15),
            new ShapeRotation.Box(5, 0, 0, 15, 3, 2));

    public CeeDuctHeaterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CIOProperties.AIRCON_HOT, false));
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
        }
        IWrenchable.playRotateSound(level, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext context,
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
    public SimulatedDeviceType<AirconCeeDevice> getDevice() {
        return CIODevices.DUCT_HEATER.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = angleDegrees(state.getValue(FACING));
        Map<Integer, Vec3> out = new HashMap<>();
        NODES.forEach((id, v) -> out.put(id, rotateY(v, angle)));
        return out;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 v = NODES.get(id);
        return v == null ? null : rotateY(v, angleDegrees(state.getValue(FACING)));
    }

    private static int angleDegrees(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    private static Vec3 rotateY(Vec3 base, int angle) {
        double dx = base.x - 0.5, dz = base.z - 0.5;
        return switch (angle) {
            case 90 -> new Vec3(0.5 - dz, base.y, 0.5 + dx);
            case 180 -> new Vec3(0.5 - dx, base.y, 0.5 - dz);
            case 270 -> new Vec3(0.5 + dz, base.y, 0.5 - dx);
            default -> base;
        };
    }

    @Override
    public Class<CeeDuctHeaterBlockEntity> getBlockEntityClass() {
        return CeeDuctHeaterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CeeDuctHeaterBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.CEE_DUCT_HEATER_BE.get();
    }
}
