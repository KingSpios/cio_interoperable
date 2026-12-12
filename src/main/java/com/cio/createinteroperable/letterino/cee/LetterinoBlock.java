package com.cio.createinteroperable.letterino.cee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.letterino.Letterino;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;

import static com.cio.createinteroperable.letterino.Letterino.FACING;
import static com.cio.createinteroperable.letterino.Letterino.MOUNT;
import static com.cio.createinteroperable.letterino.Letterino.OFFSET;
import static com.cio.createinteroperable.letterino.Letterino.PLATE;

/**
 * The CEE Letterino: a {@link Letterino} sign whose two pins are Electro Energetics nodes 0 and 1
 * ({@link LetterinoDevice}, a constant-power load sized by the shared {@link LetterinoBlockEntity}).
 * Everything else (state, chains, placement, shape, screen) is {@link Letterino}'s.
 */
public class LetterinoBlock extends SimpleElectricalDeviceBlock<LetterinoDevice> implements IBE<LetterinoBlockEntity>, Letterino.Sign {
    public LetterinoBlock(Properties properties) {
        super(properties);
        registerDefaultState(Letterino.defaultState(defaultBlockState()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, OFFSET, MOUNT, PLATE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return Letterino.placement(this, context);
    }

    /** The wrench slides the sign between the cell's back, middle and front. */
    @Override
    public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
        return originalState.cycle(OFFSET);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return Letterino.use(state, level, pos, player, hit);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Letterino.shape(state);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        Letterino.tooltip(tooltip, Component.translatable("block.createinteroperable.letterino.tooltip"),
                Component.translatable("block.createinteroperable.letterino.tooltip.rating",
                        Math.round(LetterinoBlockEntity.FULL_VOLTS), Math.round(LetterinoBlockEntity.MAX_VOLTS),
                        Math.round(LetterinoBlockEntity.MIN_VOLTS)));
    }

    // --- CEE device wiring ------------------------------------------------------------------

    @Override
    public SimulatedDeviceType<LetterinoDevice> getDevice() {
        return CIODevices.LETTERINO.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(0, getNodePosition(level, pos, state, 0), 1, getNodePosition(level, pos, state, 1));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == 0 || id == 1 ? Letterino.pinPosition(state, id) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Letterino.pinLabel(state, id);
    }

    /** 1 px pins: a 1 px pick box each, so neither swallows its neighbour. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 0.0625F;
    }

    // --- Create IBE ---------------------------------------------------------------------------

    @Override
    public Class<LetterinoBlockEntity> getBlockEntityClass() {
        return LetterinoBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends LetterinoBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.LETTERINO_BE.get();
    }
}
