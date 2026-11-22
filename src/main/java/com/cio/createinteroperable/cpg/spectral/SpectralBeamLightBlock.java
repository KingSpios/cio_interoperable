package com.cio.createinteroperable.cpg.spectral;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.patryk3211.powergrid.electricity.light.factorylight.FactoryLightBlockEntity;

/**
 * The faint light a Factory Light holding a lit spectral bulb projects down its
 * beam to the floor, in place of PG's own light 10/15 blocks: invisible,
 * air-like, no item, light {@link SpectralBulbWard#DIM_LIGHT}. Placed and
 * cleared by {@code FactoryLightProjectionMixin}; each checks every
 * {@link #CHECK_INTERVAL} ticks that such a light still shines on it, and goes
 * away otherwise (like the Streetlight's).
 */
public class SpectralBeamLightBlock extends Block {
    private static final int CHECK_INTERVAL = 40;

    public SpectralBeamLightBlock(Properties properties) {
        super(properties
                .lightLevel(state -> SpectralBulbWard.DIM_LIGHT)
                .noCollission()
                .noLootTable()
                .noOcclusion()
                .replaceable()
                .noTerrainParticles()
                .pushReaction(PushReaction.DESTROY)
                .air());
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

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (litSpectralLightAbove(level, pos)) {
            level.scheduleTick(pos, this, CHECK_INTERVAL);
        } else {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private boolean litSpectralLightAbove(ServerLevel level, BlockPos pos) {
        for (int i = 1; i <= FactoryLightBlockEntity.projectionDistance(); i++) {
            BlockPos above = pos.above(i);
            if (!level.isLoaded(above)) {
                return true; // can't tell yet; check again later
            }
            if (level.getBlockState(above).is(this)) {
                continue;
            }
            return level.getBlockEntity(above) instanceof FactoryLightBlockEntity light
                    && SpectralBulbWard.kindOf(light.getBulbState()) != null && light.getPowerLevel() > 0;
        }
        return false;
    }
}
