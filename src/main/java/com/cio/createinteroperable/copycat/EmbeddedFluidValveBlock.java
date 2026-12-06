package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.pipe.PipeKind;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import com.simibubi.create.content.fluids.pipes.valve.FluidValveBlock;
import com.simibubi.create.content.fluids.pipes.valve.FluidValveBlockEntity;
import com.simibubi.create.content.kinetics.base.IRotate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A straight Copycat Encased Pipe with a Valve Handle on it: Create's Fluid
 * Valve (turned by the handle, open or closed, nothing passes while closed) in
 * the casing's look. Made by {@link EmbeddedValves} when a handle is placed on
 * the casing's side, and turned back into the plain casing when no shaft is
 * left on it or when it's wrenched.
 *
 * <p>The model ({@code copycat/client/CopycatEncasedPipeModel}) is the casing's,
 * with a copper ring round each handle's footprint. There is no item and no
 * pointer: the valve is hidden in the casing, so its open/closed state is told
 * by the goggle tooltip ({@link EmbeddedFluidValveBlockEntity}).</p>
 */
public class EmbeddedFluidValveBlock extends FluidValveBlock {
    public EmbeddedFluidValveBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    /** Stops light like a full block, as the Copycat Encased Pipe does (see there). */
    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 15;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    public BlockEntityType<? extends FluidValveBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.EMBEDDED_FLUID_VALVE.get();
    }

    /** Whether something still drives the valve's shaft from either end of its rotation axis. */
    private boolean hasShaftNeighbour(Level level, BlockPos pos, BlockState state) {
        Direction.Axis axis = getRotationAxis(state);
        for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
            Direction side = Direction.fromAxisAndDirection(axis, sign);
            BlockPos neighbourPos = pos.relative(side);
            BlockState neighbour = level.getBlockState(neighbourPos);
            if (neighbour.getBlock() instanceof IRotate rotate
                    && rotate.hasShaftTowards(level, neighbourPos, neighbour, side.getOpposite())) {
                return true;
            }
        }
        return false;
    }

    /** With no shaft left, it's just a casing again. */
    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean moving) {
        super.neighborChanged(state, level, pos, block, fromPos, moving);
        if (!level.isClientSide && !hasShaftNeighbour(level, pos, state)) {
            level.scheduleTick(pos, this, 2);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.tick(state, level, pos, random);
        if (!hasShaftNeighbour(level, pos, state)) {
            toCasing(level, pos, state);
        }
    }

    /** A plain wrench takes the valve out and leaves the casing; sneak-wrench dismantles it like any block. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (!level.isClientSide) {
            toCasing(level, context.getClickedPos(), state);
        }
        return InteractionResult.SUCCESS;
    }

    /** Swaps the valve for the Copycat Encased Pipe it came from, casing and flow kept. */
    public static void toCasing(Level level, BlockPos pos, BlockState valve) {
        if (!(level.getBlockEntity(pos) instanceof EmbeddedFluidValveBlockEntity entity)) {
            return;
        }
        PipeKind pipe = entity.pipe();
        BlockState material = entity.material();
        ItemStack consumed = entity.consumedItem();
        Direction.Axis pipeAxis = getPipeAxis(valve);
        BlockState casing = CIOBlocks.COPYCAT_ENCASED_PIPE.get().defaultBlockState();
        for (Direction side : Direction.values()) {
            casing = casing.setValue(EncasedPipeBlock.FACING_TO_PROPERTY_MAP.get(side), side.getAxis() == pipeAxis);
        }
        FluidTransportBehaviour.cacheFlows(level, pos);
        level.setBlockAndUpdate(pos, casing);
        FluidTransportBehaviour.loadFlows(level, pos);
        if (level.getBlockEntity(pos) instanceof CopycatEncasedPipeBlockEntity back) {
            back.setPipe(pipe);
            if (!CopycatPipeBlocks.isCopycatBase(material)) {
                back.setMaterial(material, consumed);
            }
        }
    }

    /**
     * The casing item (loot table) plus the pipe inside. The block it wore is used up, like a
     * Create Copycat's: breaking the valve drops nothing of it. (Wrenching the valve back to a
     * casing keeps it on the casing, where the wrench returns it.)
     */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        drops.add(new ItemStack(pipeAt(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY)).pipe()));
        return drops;
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(pipeAt(level.getBlockEntity(pos)).pipe());
    }

    private static PipeKind pipeAt(@Nullable BlockEntity be) {
        return be instanceof PipeCasing casing ? casing.pipe() : PipeKind.COPPER;
    }

    // --- Feel like the block it copies: sound, mining speed and tool. ---

    private static BlockState materialAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PipeCasing casing ? casing.material() : CopycatPipeBlocks.copycatBase();
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, Entity entity) {
        return materialAt(level, pos).getSoundType();
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return materialAt(level, pos).getDestroyProgress(player, level, pos);
    }

    @Override
    public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
        return materialAt(level, pos).canHarvestBlock(level, pos, player);
    }

    @Override
    public boolean addLandingEffects(BlockState state, ServerLevel level, BlockPos pos, BlockState state2,
                                     LivingEntity entity, int particles) {
        return materialAt(level, pos).addLandingEffects(level, pos, state2, entity, particles);
    }

    @Override
    public boolean addRunningEffects(BlockState state, Level level, BlockPos pos, Entity entity) {
        return materialAt(level, pos).addRunningEffects(level, pos, entity);
    }
}
