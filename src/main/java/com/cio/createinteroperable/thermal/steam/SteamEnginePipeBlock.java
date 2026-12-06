package com.cio.createinteroperable.thermal.steam;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.copycat.CopycatEncasedPipeBlockEntity;
import com.cio.createinteroperable.pipe.PipeKind;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity;
import com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.ticks.TickPriority;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Placeholder connector between a Steam-Outlet-fed pipe network and a Create
 * Steam Engine: a plain fluid pipe of any {@link PipeKind} (Create's, or
 * Create: Encased's andesite / brass / zinc) turns into this encased pipe when
 * a Steam Engine is placed against it, and turns back into that same pipe when
 * the engine goes (so the encasing is never a free casing — it drops the pipe,
 * like Create's own encased pipe).
 *
 * <p>A real {@link EncasedPipeBlock} (same six connection properties, Create's
 * pipe transport behaviour), so it stays part of the pipe network. It looks like
 * Create's copper-encased pipe whatever the kind (a static blockstate; Create:
 * Encased's pipes are supported for function only); its block entity is the
 * Copycat Encased Pipe's, used just to remember the kind. {@link #ENGINE_FACE}
 * is the one face carrying the engine: its pipe connection is always off, and
 * only one engine fits per pipe block (see {@code SteamEngineBlockMixin} and
 * {@link SteamEnginePipeEvents}). The engine draws from every boiler the network
 * reaches through a Steam Outlet — see {@link SteamEngineNetwork}.</p>
 */
public class SteamEnginePipeBlock extends EncasedPipeBlock {
    public static final DirectionProperty ENGINE_FACE = BlockStateProperties.FACING;

    public SteamEnginePipeBlock(Properties properties) {
        super(properties, CreateSteamBlocks::copperCasing);
        registerDefaultState(defaultBlockState().setValue(ENGINE_FACE, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder.add(ENGINE_FACE));
    }

    /** Turns the plain pipe at {@code pipePos} into this block with its engine on {@code engineFace}. */
    public static void encase(Level level, BlockPos pipePos, BlockState pipeState, Direction engineFace) {
        PipeKind kind = PipeKind.ofPipe(pipeState);
        if (kind == null) {
            return;
        }
        BlockState encased = transferSixWayProperties(pipeState, CIOBlocks.STEAM_ENGINE_PIPE.get().defaultBlockState())
                .setValue(ENGINE_FACE, engineFace)
                .setValue(FACING_TO_PROPERTY_MAP.get(engineFace), false);
        FluidTransportBehaviour.cacheFlows(level, pipePos);
        level.setBlockAndUpdate(pipePos, encased);
        FluidTransportBehaviour.loadFlows(level, pipePos);
        if (level.getBlockEntity(pipePos) instanceof CopycatEncasedPipeBlockEntity casing) {
            casing.setPipe(kind);
        }
    }

    /** Whether a Steam Engine is attached to this pipe's {@link #ENGINE_FACE}. */
    public static boolean hasEngine(Level level, BlockPos pipePos, BlockState state) {
        Direction face = state.getValue(ENGINE_FACE);
        BlockState engine = level.getBlockState(pipePos.relative(face));
        return CreateSteamBlocks.isSteamEngine(engine) && SteamEngineBlock.getConnectedDirection(engine) == face;
    }

    private static PipeKind pipeAt(@Nullable BlockEntity be) {
        return be instanceof CopycatEncasedPipeBlockEntity casing ? casing.pipe() : PipeKind.COPPER;
    }

    /** The pipe inside, whichever kind it is (the loot table drops nothing of its own). */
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

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity be) {
        return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, new ItemStack(pipeAt(be).pipe()));
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block otherBlock, BlockPos neighborPos,
                                boolean isMoving) {
        if (!level.isClientSide && neighborPos.equals(pos.relative(state.getValue(ENGINE_FACE)))) {
            level.scheduleTick(pos, this, 1, TickPriority.HIGH);
        }
        super.neighborChanged(state, level, pos, otherBlock, neighborPos, isMoving);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!hasEngine(level, pos, state)) {
            pipeAt(level.getBlockEntity(pos)).unencase(level, pos, state);
            return;
        }
        super.tick(state, level, pos, random);
    }

    /** No un-encasing by wrench while the engine is on: the engine would lose its mount. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public BlockEntityType<? extends FluidPipeBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.STEAM_ENGINE_PIPE.get();
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return super.rotate(state, rotation).setValue(ENGINE_FACE, rotation.rotate(state.getValue(ENGINE_FACE)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return super.mirror(state, mirror).setValue(ENGINE_FACE, mirror.mirror(state.getValue(ENGINE_FACE)));
    }

    /** The connector this engine sits on, or null when it sits on something else (a real tank). */
    @Nullable
    public static BlockPos connectorBehind(Level level, BlockPos enginePos, BlockState engineState) {
        if (!CreateSteamBlocks.isSteamEngine(engineState)) {
            return null;
        }
        Direction face = SteamEngineBlock.getConnectedDirection(engineState);
        BlockPos pipePos = enginePos.relative(face.getOpposite());
        BlockState pipeState = level.getBlockState(pipePos);
        if (pipeState.getBlock() instanceof SteamEnginePipeBlock && pipeState.getValue(ENGINE_FACE) == face) {
            return pipePos;
        }
        return null;
    }
}
