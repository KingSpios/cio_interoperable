package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.letsdo.AlpineFixture;
import com.cio.createinteroperable.letsdo.BathtubSupply;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import com.cio.createinteroperable.CIOConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;

/**
 * Attached (by {@code UrbanFixtureBlockMixin}) to Urban Decor's sink, faucet and
 * shower. Urban Decor's own blocks have no block entity at all, which Create's
 * pipes need before they will even look for a fluid handler.
 *
 * <p>Pipes fill a {@link PipeFluidBuffer}; while the tap is open ({@code on}) the
 * fixture pays for its water out of that buffer every {@link #PAY_INTERVAL}
 * ticks, and a faucet or shower with an empty buffer drinks from a tank it
 * touches. A tap that cannot pay closes itself. A running shower also washes
 * harmful effects off, and gently heals, whoever stands under it.
 */
public class UrbanFixtureBlockEntity extends BlockEntity {
    /** Ticks between payments for the water a running tap uses. */
    private static final int PAY_INTERVAL = 10;
    private static final int SHOWER_INTERVAL = 20;

    /** Client: how fast a sink basin fills while its tap runs (3 s), and drains once it is shut (5 s), per tick. */
    private static final float BASIN_FILL_STEP = 1.0F / 60.0F;
    private static final float BASIN_DRAIN_STEP = 1.0F / 100.0F;

    private final PipeFluidBuffer supply = new PipeFluidBuffer(this, UrbanFixtures::supplyRequired);
    private int runningTicks;
    // client: how full the basin of a sink is drawn, 0..1 (this tick and last, for smooth frames)
    private float basinFill;
    private float prevBasinFill;

    public UrbanFixtureBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_FIXTURE.get(), pos, state);
    }

    public PipeFluidBuffer supply() {
        return supply;
    }

    public UrbanFixtures.Kind kind() {
        UrbanFixtures.Kind kind = UrbanFixtures.kindOf(getBlockState());
        return kind == null ? UrbanFixtures.Kind.SINK : kind;
    }

    /** Millibuckets this fixture draws per second while its tap runs. */
    public int costPerSecond() {
        return kind().mbPerSecond();
    }

    /** Whether {@code mb} could be drawn right now (buffer, or for a faucet / shower a touching tank). */
    public boolean hasWaterFor(int mb) {
        if (supply.amount() >= mb) {
            return true;
        }
        return level != null && kind().drinksFromTanks() && BathtubSupply.findWater(level, worldPosition) != null;
    }

    /** Pays {@code mb} of water: the buffer first, then a touching tank. False (and nothing lost beyond the buffer) if short. */
    public boolean draw(int mb) {
        if (level == null) {
            return false;
        }
        int missing = mb - supply.take(mb);
        if (missing > 0 && kind().drinksFromTanks()) {
            missing -= BathtubSupply.drainWater(level, worldPosition, missing);
        }
        return missing <= 0;
    }

    /**
     * Client: a sink's basin fills while its tap is open and drains slowly after
     * (the water itself is only drawn, see {@code UrbanSinkRenderer}). Taps and
     * showers have no basin.
     */
    public static void clientTick(Level level, BlockPos pos, BlockState state, UrbanFixtureBlockEntity fixture) {
        if (fixture.kind() != UrbanFixtures.Kind.SINK) {
            return;
        }
        BooleanProperty on = UrbanFixtures.onProperty(state);
        boolean running = on != null && state.getValue(on);
        fixture.prevBasinFill = fixture.basinFill;
        fixture.basinFill = running
                ? Math.min(1.0F, fixture.basinFill + BASIN_FILL_STEP)
                : Math.max(0.0F, fixture.basinFill - BASIN_DRAIN_STEP);
    }

    /** Client: how full the basin is drawn this frame, 0..1. */
    public float basinFill(float partialTick) {
        return prevBasinFill + (basinFill - prevBasinFill) * partialTick;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, UrbanFixtureBlockEntity fixture) {
        BooleanProperty on = UrbanFixtures.onProperty(state);
        if (on == null || !state.getValue(on)) {
            fixture.runningTicks = 0;
            return;
        }
        fixture.runningTicks++;
        if (UrbanFixtures.supplyRequired() && fixture.runningTicks % PAY_INTERVAL == 0
                && !fixture.draw(Math.max(1, fixture.costPerSecond() * PAY_INTERVAL / 20))) {
            level.setBlock(pos, state.setValue(on, false), Block.UPDATE_ALL);
            AlpineFixture.runDry(level, pos);
            return;
        }
        if (fixture.kind() == UrbanFixtures.Kind.SHOWER && fixture.runningTicks % SHOWER_INTERVAL == 0) {
            fixture.washBathers(level, pos);
        }
    }

    /** Whoever stands in the column under the shower head. */
    private void washBathers(Level level, BlockPos pos) {
        boolean cleanse = CIOConfig.UD_SHOWER_CLEANSES.get();
        boolean heal = CIOConfig.UD_SHOWER_REGENERATION.get();
        if (!cleanse && !heal) {
            return;
        }
        AABB column = new AABB(pos.getX() - 0.1, pos.getY() - 2.6, pos.getZ() - 0.1,
                pos.getX() + 1.1, pos.getY() + 0.4, pos.getZ() + 1.1);
        for (Player player : level.getEntitiesOfClass(Player.class, column, Player::isAlive)) {
            if (cleanse) {
                UrbanCleansing.removeHarmful(player);
            }
            if (heal) {
                MobEffectInstance current = player.getEffect(MobEffects.REGENERATION);
                if (current == null || current.getAmplifier() == 0 && current.getDuration() < 3 * SHOWER_INTERVAL) {
                    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 4 * SHOWER_INTERVAL, 0, true, false, true));
                }
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        supply.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        supply.load(tag);
    }
}
