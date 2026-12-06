package com.cio.createinteroperable.streetlight;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The light a Streetlight projects below it (see {@link StreetlightCore}):
 * invisible, air-like, no item. Each grid registers its own; each checks every
 * {@link #CHECK_INTERVAL} ticks that a lit Streetlight of either grid still
 * stands above it, and goes away otherwise.
 */
public class StreetlightLightBlock extends Block {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 1, 15);
    private static final int CHECK_INTERVAL = 200; // a safety net now: the lamp itself clears and refreshes its column

    public StreetlightLightBlock(Properties properties) {
        super(properties
                .lightLevel(state -> state.getValue(LEVEL))
                .noCollission()
                .noLootTable()
                .noOcclusion()
                .replaceable()
                .noTerrainParticles()
                .pushReaction(PushReaction.DESTROY)
                .air());
        registerDefaultState(defaultBlockState().setValue(LEVEL, 15));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (!oldState.is(this)) {
            level.scheduleTick(pos, this, CHECK_INTERVAL);
        }
    }

    /** A block next to the column changed: the lamp above re-projects (its own placing and clearing is ignored there). */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean moving) {
        if (!level.isClientSide && !(block instanceof StreetlightLightBlock)) {
            notifyLampAbove(level, pos);
        }
        super.neighborChanged(state, level, pos, block, fromPos, moving);
    }

    /** Replaced by a real block (not just relit): the lamp above re-projects. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !newState.is(this)) {
            notifyLampAbove(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    private static void notifyLampAbove(Level level, BlockPos pos) {
        for (int i = 1; i <= StreetlightCore.MAX_REACH; i++) {
            BlockPos above = pos.above(i);
            if (!level.isLoaded(above)) {
                return;
            }
            BlockState state = level.getBlockState(above);
            if (state.hasProperty(Streetlight.BULB) && state.hasProperty(Streetlight.LIGHT)) {
                StreetlightCore.requestReproject(level, above);
                return;
            }
            if (!(state.getBlock() instanceof StreetlightLightBlock || state.isAir()
                    || StreetlightCore.letsLightThrough(level, above, state))) {
                return;
            }
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (hasLitLampAbove(level, pos)) {
            level.scheduleTick(pos, this, CHECK_INTERVAL);
        } else {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private boolean hasLitLampAbove(ServerLevel level, BlockPos pos) {
        for (int i = 1; i <= StreetlightCore.MAX_REACH; i++) {
            BlockPos above = pos.above(i);
            if (!level.isLoaded(above)) {
                return true; // can't tell yet; check again later
            }
            BlockState state = level.getBlockState(above);
            if (state.getBlock() instanceof StreetlightLightBlock || state.isAir()
                    || (!(state.hasProperty(Streetlight.BULB) && state.hasProperty(Streetlight.LIGHT))
                        && StreetlightCore.letsLightThrough(level, above, state))) {
                continue; // the light reaches past these (plants, fences, a phone on the pole...)
            }
            return state.hasProperty(Streetlight.BULB) && state.hasProperty(Streetlight.LIGHT) && state.getValue(Streetlight.LIGHT) > 0;
        }
        return false;
    }
}
