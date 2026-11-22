package com.cio.createinteroperable.cpg.spectral;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.light.bulb.LightBulbState;
import org.patryk3211.powergrid.electricity.light.fixture.AbstractLightFixtureBlockEntity;

/**
 * Where the spectral bulbs are, for the two things that can't ask a fixture's
 * block entity directly.
 * <ul>
 *   <li><b>Light.</b> PG fixtures glow by their {@code POWER} blockstate,
 *   which knows nothing of which bulb is in them, so a mixin routes their
 *   {@code getLightEmission(state, level, pos)} through
 *   {@link #lightEmission}. The light engine asks off the main thread, where
 *   {@code Level#getBlockEntity} returns null on a server, so the fixtures
 *   holding a spectral bulb are kept in a concurrent set per side and
 *   dimension, updated by the fixture itself when its bulb changes
 *   ({@link #fixtureChanged}, from a mixin) and relit then.</li>
 *   <li><b>Spawning.</b> A lit bulb marks itself active every second
 *   ({@link #markActive}); natural hostile spawns within
 *   {@link SpectralBulbEffects#WARD_RADIUS} of one seen in the last
 *   {@link #ACTIVE_TICKS} ticks are refused ({@link #onPositionCheck}).</li>
 * </ul>
 */
public final class SpectralBulbWard {
    /** Light level of a lit fixture holding a spectral bulb, and of its Factory Light beam (PG's bulbs: 10 low power, 15 full). */
    public static final int DIM_LIGHT = 3;
    private static final long ACTIVE_TICKS = 60;
    private static final Set<MobSpawnType> WARDED_SPAWNS = EnumSet.of(
            MobSpawnType.NATURAL, MobSpawnType.CHUNK_GENERATION, MobSpawnType.PATROL, MobSpawnType.EVENT);

    private static final Map<ResourceKey<Level>, Set<Long>> FIXTURES_SERVER = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Set<Long>> FIXTURES_CLIENT = new ConcurrentHashMap<>();
    /** Server thread only: lit bulbs and the game time each was last seen lit. */
    private static final Map<ResourceKey<Level>, Long2LongMap> ACTIVE = new HashMap<>();

    private SpectralBulbWard() {
    }

    private static Set<Long> fixtures(Level level) {
        return (level.isClientSide ? FIXTURES_CLIENT : FIXTURES_SERVER)
                .computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet());
    }

    /** The kind of spectral bulb in a fixture, or null for none / any other bulb. */
    @Nullable
    public static SpectralKind kindOf(@Nullable LightBulbState bulb) {
        return bulb instanceof SpectralBulb.State state ? state.kind() : null;
    }

    /**
     * A fixture's bulb was set, swapped or loaded: track it, and if that changed
     * relight the block and (client) re-mesh it, for the lens of
     * {@code SpectralFixtureModel} &mdash; the bulb can arrive after the blockstate.
     */
    public static void fixtureChanged(AbstractLightFixtureBlockEntity fixture) {
        Level level = fixture.getLevel();
        if (level == null) {
            return;
        }
        long pos = fixture.getBlockPos().asLong();
        Set<Long> set = fixtures(level);
        boolean changed = kindOf(fixture.getBulbState()) != null ? set.add(pos) : set.remove(pos);
        if (level.isClientSide) {
            // also on a UV <-> IR swap, which leaves the set alone
            BlockState state = fixture.getBlockState();
            level.sendBlockUpdated(fixture.getBlockPos(), state, state, Block.UPDATE_IMMEDIATE);
        }
        if (changed) {
            level.getLightEngine().checkBlock(fixture.getBlockPos());
        }
    }

    /** A PG fixture's light: its own (from {@code POWER}), dimmed to {@link #DIM_LIGHT} while it holds a spectral bulb. */
    public static int lightEmission(BlockState state, BlockGetter getter, BlockPos pos) {
        int light = state.getLightEmission();
        if (light <= DIM_LIGHT) {
            return light;
        }
        Level level = getter instanceof Level l ? l : getter instanceof LevelChunk chunk ? chunk.getLevel() : null;
        if (level == null) {
            return light;
        }
        Set<Long> set = (level.isClientSide ? FIXTURES_CLIENT : FIXTURES_SERVER).get(level.dimension());
        return set != null && set.contains(pos.asLong()) ? DIM_LIGHT : light;
    }

    static void markActive(ServerLevel level, BlockPos pos) {
        ACTIVE.computeIfAbsent(level.dimension(), k -> new Long2LongOpenHashMap()).put(pos.asLong(), level.getGameTime());
    }

    /** Refuses natural hostile spawns near a lit spectral bulb. */
    public static void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        if (!(event.getEntity() instanceof Enemy) || !WARDED_SPAWNS.contains(event.getSpawnType())) {
            return;
        }
        ServerLevel level = event.getLevel().getLevel();
        Long2LongMap active = ACTIVE.get(level.dimension());
        if (active == null || active.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        // (a mark from the future is left over from another world in this session)
        active.long2LongEntrySet().removeIf(e -> now - e.getLongValue() > ACTIVE_TICKS || now < e.getLongValue());
        int r = SpectralBulbEffects.WARD_RADIUS;
        for (long packed : active.keySet()) {
            int x = BlockPos.getX(packed), y = BlockPos.getY(packed), z = BlockPos.getZ(packed);
            if (Math.abs(event.getX() - (x + 0.5)) <= r && Math.abs(event.getY() - (y + 0.5)) <= r && Math.abs(event.getZ() - (z + 0.5)) <= r) {
                event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
                return;
            }
        }
    }
}
