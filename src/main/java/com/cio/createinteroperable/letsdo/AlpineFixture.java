package com.cio.createinteroperable.letsdo;

import com.cio.createinteroperable.CIOConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Duck interface implemented (by {@code AlpineWhispersSinkEntityMixin} /
 * {@code AlpineWhispersBathtubEntityMixin}) on Alpine Whispers 1.0.4+'s own sink
 * and bathtub block entities, so CIO can plumb them without a compile-time
 * dependency on Alpine Whispers.
 *
 * <p>Alpine Whispers animates both fixtures filling from their tap (falling
 * water, sloshing, a rising surface). CIO keeps all of that and only decides
 * whether the tap gets water: pipes fill a {@link PipeFluidBuffer} on the
 * fixture ({@link SinkSupplyCompat}), and the tap drinks from it while it runs.
 * When the buffer runs out the tap closes by itself, so the animation never
 * shows water that isn't there.
 */
public interface AlpineFixture {

    /** The water pipes have delivered to this fixture. */
    PipeFluidBuffer cio$supply();

    /**
     * Called at the head of Alpine Whispers' own server tick while
     * {@link CIOConfig#SINK_REQUIRE_PIPE_SUPPLY} is on. Pays for this tick's
     * water; returns false (skip Alpine Whispers' tick) if the tap had to close.
     */
    boolean cio$tickSupply();

    /** Alpine Whispers' sink / washbasin: a 0..3 basin filled one level per 40 ticks while the tap is open. */
    interface Sink extends AlpineFixture {
        /** Alpine Whispers' {@code SinkBlockEntity.MAX_LEVEL}. */
        int BASIN_LEVELS = 3;
        /** Alpine Whispers' {@code SinkBlockEntity.FILL_TICKS}. */
        int LEVEL_TICKS = 40;

        boolean cio$tapOpen();

        int cio$waterLevel();
    }

    /** Alpine Whispers' bathtub: a timed fill that the tap advances one tick at a time. */
    interface Bathtub extends AlpineFixture {
        boolean cio$filling();

        /** 0..1. */
        float cio$fillRatio();

        /** Stop the tap where it is (the water already in stays). */
        void cio$closeTap();
    }

    /** One sink level is a third of {@link CIOConfig#SINK_FILL_COST_MB} (a full basin). */
    static int sinkLevelCostMb() {
        return Math.max(1, (CIOConfig.SINK_FILL_COST_MB.get() + Sink.BASIN_LEVELS - 1) / Sink.BASIN_LEVELS);
    }

    /**
     * Faces a pipe may feed the fixture from: a sink's bottom or back, any side
     * of the bathtub's head but the top.
     */
    static boolean acceptsPipe(BlockState state, @Nullable Direction side) {
        if (side == null) {
            return true;
        }
        if (SinkStates.partName(state) != null) {
            return side != Direction.UP;
        }
        Direction facing = SinkStates.facing(state);
        return side == Direction.DOWN || (facing != null && side == facing.getOpposite());
    }

    /** "No supply" / "dry" on the action bar, plus a puff and a hiss at the tap. Server side. */
    static void refuse(Level level, @Nullable Player player, PipeFluidBuffer supply, BlockPos tap) {
        if (player != null) {
            String key = supply.hasLiveSupply()
                    ? "message.createinteroperable.fixture.dry"
                    : "message.createinteroperable.fixture.no_supply";
            player.displayClientMessage(Component.translatable(key), true);
        }
        runDry(level, tap);
    }

    /** The tap ran out: a puff and a hiss at {@code tap}. Server side. */
    static void runDry(Level level, BlockPos tap) {
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.CLOUD, tap.getX() + 0.5, tap.getY() + 0.4, tap.getZ() + 0.5,
                    6, 0.08, 0.04, 0.08, 0.01);
        }
        level.playSound(null, tap, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.25F, 1.6F);
    }
}
