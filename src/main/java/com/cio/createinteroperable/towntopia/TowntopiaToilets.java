package com.cio.createinteroperable.towntopia;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.villagers.core.Profession;
import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.cio.createinteroperable.compat.TowntopiaSeats;
import com.cio.createinteroperable.compat.TowntopiaWater;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Leisure visits to a Refurbished toilet (behind config "Special Integration #TT33"). Each time a villager starts a
 * leisure slice there is a {@link #CHANCE} (10 %) that it uses a toilet instead of the usual pick, if a free one in the
 * village is within {@link #RADIUS} blocks and the boost for the day is not used up. The boost is +5 wellbeing, at most
 * {@link #DAILY_CAP} a day per villager, and the flush takes 250 mB from the tank when it stands up (no water left then: no flush, no boost) (kept in the villager's persistent data, {@code cio_tt_toilet}). Children
 * play instead.
 */
public final class TowntopiaToilets {
    private static final float CHANCE = 0.10F;
    private static final float BOOST = 5.0F;
    private static final float DAILY_CAP = 5.0F;
    private static final int RADIUS = 16;

    private TowntopiaToilets() {
    }

    /** The leisure pick: a toilet visit, or null to let TownTopia choose. */
    @Nullable
    public static Activity maybe(Activity.Context ctx) {
        if (!TowntopiaDoors.active() || ctx.mgr() == null || ctx.npc() == null) {
            return null;
        }
        NpcEntity npc = ctx.npc();
        if (npc.getProfession() == Profession.CHILD || npc.getRandom().nextFloat() >= CHANCE
            || gainedToday(npc, ctx.level()) >= DAILY_CAP) {
            return null;
        }
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) {
            return null;
        }
        BlockPos me = npc.blockPosition();
        BlockPos best = null;
        BlockPos bestStand = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = me.getY() - 3; y <= me.getY() + 3; y++) {
            for (int x = me.getX() - RADIUS; x <= me.getX() + RADIUS; x++) {
                for (int z = me.getZ() - RADIUS; z <= me.getZ() + RADIUS; z++) {
                    cursor.set(x, y, z);
                    double d = cursor.distSqr(me);
                    if (d >= bestDist || d > RADIUS * RADIUS || !ctx.level().isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = ctx.level().getBlockState(cursor);
                    if (!TowntopiaSeats.isToilet(state) || !ctx.mgr().contains(cursor)
                        || TowntopiaSeats.playerSeated(ctx.level(), cursor)
                        || TowntopiaWater.tankMb(ctx.level(), cursor) < TowntopiaWater.FLUSH_MB) {
                        continue;
                    }
                    BlockPos stand = standFor(graph, cursor, state);
                    if (stand != null) {
                        bestDist = d;
                        best = cursor.immutable();
                        bestStand = stand;
                    }
                }
            }
        }
        return best == null ? null
            : new ToiletActivity(best, bestStand, TowntopiaSeats.isStandingToilet(ctx.level().getBlockState(best)));
    }

    @Nullable
    private static BlockPos standFor(NavGraph graph, BlockPos toilet, BlockState state) {
        Direction front = TowntopiaSeats.front(state);
        for (Direction side : new Direction[]{front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite()}) {
            BlockPos tile = toilet.relative(side);
            NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
            if (node != null && node.isRoutable()) {
                return tile;
            }
        }
        return null;
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static float gainedToday(NpcEntity npc, ServerLevel level) {
        CompoundTag data = ToiletActivity.data(npc);
        return data.getLong("day") == day(level) ? data.getFloat("gained") : 0.0F;
    }

    /** Flushes (250 mB and a vanilla water or brewing-stand sound), then pays the boost, capped per day. Returns what was paid, -1 with no water. */
    static int reward(VillagerBrain brain, NpcEntity npc, ServerLevel level, BlockPos toilet) {
        if (!TowntopiaWater.drawTank(level, toilet, TowntopiaWater.FLUSH_MB)) {
            return -1;
        }
        level.playSound(null, toilet, npc.getRandom().nextBoolean() ? SoundEvents.BREWING_STAND_BREW : SoundEvents.WATER_AMBIENT,
            SoundSource.BLOCKS, 0.7F, 0.95F + npc.getRandom().nextFloat() * 0.1F);
        float already = gainedToday(npc, level);
        float pay = Math.max(0.0F, Math.min(BOOST, DAILY_CAP - already));
        if (pay > 0.0F) {
            brain.needs().addWellbeing(pay);
            CompoundTag data = new CompoundTag();
            data.putLong("day", day(level));
            data.putFloat("gained", already + pay);
            npc.getPersistentData().put("cio_tt_toilet", data);
        }
        return Math.round(pay);
    }
}
