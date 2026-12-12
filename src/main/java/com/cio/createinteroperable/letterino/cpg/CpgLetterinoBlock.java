package com.cio.createinteroperable.letterino.cpg;

import com.cio.createinteroperable.letterino.Letterino;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import com.cio.createinteroperable.modules.PowerGridModule;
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
import org.patryk3211.powergrid.collections.ModdedTags;
import org.patryk3211.powergrid.electricity.base.ElectricBlock;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.ITerminalPlacement;
import org.patryk3211.powergrid.electricity.base.TerminalBoundingBox;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.cio.createinteroperable.letterino.Letterino.FACING;
import static com.cio.createinteroperable.letterino.Letterino.MOUNT;
import static com.cio.createinteroperable.letterino.Letterino.OFFSET;
import static com.cio.createinteroperable.letterino.Letterino.PLATE;

/**
 * The Power Grid Letterino: the same {@link Letterino} sign (models, chains, panels, screen) with its
 * two pins Power Grid terminals ({@link CpgLetterinoBlockEntity} draws the power). A CEE and a CPG
 * Letterino never chain together.
 */
public class CpgLetterinoBlock extends Block implements IElectric, IBE<CpgLetterinoBlockEntity>, Letterino.Sign {
    /** A pin's terminal: its 1 px cube, wherever the state (offset, mount, facing) puts it. */
    private static final Map<BlockState, TerminalBoundingBox[]> TERMINALS = new ConcurrentHashMap<>();

    public CpgLetterinoBlock(Properties properties) {
        super(properties);
        registerDefaultState(Letterino.defaultState(defaultBlockState()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OFFSET, MOUNT, PLATE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return Letterino.placement(this, context);
    }

    /** The wrench slides the sign between the cell's back, middle and front; the wires follow the pins. */
    @Override
    public BlockState getRotatedBlockState(BlockState originalState, Direction targetedFace) {
        return originalState.cycle(OFFSET);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        InteractionResult result = IElectric.super.onWrenched(state, context);
        if (result == InteractionResult.SUCCESS && !context.getLevel().isClientSide) {
            ElectricBlock.refreshConnectionEntities(context.getLevel(), context.getClickedPos());
        }
        return result;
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
        Letterino.tooltip(tooltip, Component.translatable("block.createinteroperable.cpg_letterino.tooltip"),
                Component.translatable("block.createinteroperable.letterino.tooltip.rating",
                        Math.round(LetterinoBlockEntity.FULL_VOLTS), Math.round(LetterinoBlockEntity.MAX_VOLTS),
                        Math.round(LetterinoBlockEntity.MIN_VOLTS)));
    }

    // --- Power Grid ---------------------------------------------------

    @Override
    public int terminalCount() {
        return 2;
    }

    @Nullable
    @Override
    public ITerminalPlacement terminal(BlockState state, int index) {
        if (index < 0 || index > 1 || !state.hasProperty(MOUNT)) {
            return null;
        }
        return TERMINALS.computeIfAbsent(state, CpgLetterinoBlock::terminalsFor)[index];
    }

    private static TerminalBoundingBox[] terminalsFor(BlockState state) {
        TerminalBoundingBox[] boxes = new TerminalBoundingBox[2];
        for (int pin = 0; pin < 2; pin++) {
            Vec3 at = Letterino.pinPosition(state, pin).scale(16);
            boxes[pin] = new TerminalBoundingBox(Letterino.pinLabel(state, pin),
                    at.x - 0.75, at.y - 0.75, at.z - 0.75, at.x + 0.75, at.y + 0.75, at.z + 0.75);
        }
        return boxes;
    }

    /** Every Power Grid wire. */
    @Override
    public boolean accepts(ItemStack wireStack) {
        return wireStack.is(ModdedTags.Item.WIRES.tag);
    }

    // --- Create IBE ---------------------------------------------------

    @Override
    public Class<CpgLetterinoBlockEntity> getBlockEntityClass() {
        return CpgLetterinoBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CpgLetterinoBlockEntity> getBlockEntityType() {
        return PowerGridModule.CPG_LETTERINO_BE.get();
    }
}
