package com.cio.createinteroperable.towntopia;

import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.stats.VillagerStats;
import com.cio.createinteroperable.compat.TowntopiaWater;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * Thirst while the village is unloaded ({@link TowntopiaThirst} for the stat). TownTopia catches a village up when it
 * loads again, day by day, in {@code AwayHealth.live}: it drains hunger phase by phase ({@code pass}) and serves meals.
 * The same two steps for thirst: it drains by the phase's length (work dries more, sleep barely), a villager under 25
 * awake loses wellbeing for the time spent there, and a villager at 55 or under in an awake phase drinks, up to four
 * drinks of 250 mB, from what the village holds: its filled sinks and basins, then its water cauldrons, then water
 * bottles in its storage (the empty bottle goes back). The draws are real, the same as in play. There is no
 * water-source drinking offline.
 *
 * <p>The supply is looked up the first time someone needs a drink in a catch-up day, and dropped when the day is done.
 */
public final class AwayThirst {
    private static final float MISERABLE = 25.0F;
    private static final float MISERABLE_WELLBEING_PER_TICK = 0.01F;
    private static final float DRAIN_AWAKE = 0.0065F;
    private static final float DRAIN_ASLEEP = 0.0012F;

    private static ServerLevel level;
    private static VillageManager mgr;
    private static Supply supply;

    private AwayThirst() {
    }

    public static void begin(ServerLevel serverLevel, VillageManager manager) {
        level = serverLevel;
        mgr = manager;
        supply = null;
    }

    public static void end() {
        level = null;
        mgr = null;
        supply = null;
    }

    /** One villager's {@code ticks} of a catch-up phase. {@code exertion} is the work part of the hunger rate. */
    public static void pass(Object needs, boolean night, float exertion, long ticks) {
        if (!TowntopiaThirst.enabled() || !(needs instanceof ThirstStat stat) || ticks <= 0L) {
            return;
        }
        float rate = night ? DRAIN_ASLEEP : DRAIN_AWAKE + exertion * TowntopiaThirst.EXERTION_FACTOR;
        float start = stat.cio$thirst();
        float end = Math.max(0.0F, start - rate * ticks);
        stat.cio$setThirst(end);
        if (!night && end < MISERABLE) {
            long below = start <= MISERABLE ? ticks : (long) ((MISERABLE - end) / rate);
            ((VillagerStats) needs).addWellbeing(-MISERABLE_WELLBEING_PER_TICK * Math.min(ticks, below));
        }
        if (!night && level != null) {
            for (int i = 0; i < 4 && stat.cio$thirst() <= TowntopiaThirst.LOW && stat.cio$thirst() < TowntopiaThirst.TARGET; i++) {
                if (!supply().drink()) {
                    break;
                }
                stat.cio$setThirst(stat.cio$thirst() + TowntopiaThirst.PER_DRINK);
            }
        }
    }

    private static Supply supply() {
        if (supply == null) {
            supply = new Supply(level, mgr);
        }
        return supply;
    }

    /** The village's water, found once. */
    private static final class Supply {
        private final ServerLevel level;
        private final List<BlockPos> sinks = new ArrayList<>();
        private final List<BlockPos> cauldrons = new ArrayList<>();
        private final List<StorageBuilding> storages = new ArrayList<>();

        Supply(ServerLevel level, VillageManager mgr) {
            this.level = level;
            NavGraph graph = mgr.getGraph();
            if (graph != null) {
                this.scan(graph, mgr);
            }
            for (Building building : mgr.getBuildings()) {
                if (building instanceof StorageBuilding storage && storage.isValid()) {
                    this.storages.add(storage);
                }
            }
        }

        private void scan(NavGraph graph, VillageManager mgr) {
            for (int cx = graph.getBoundsMinX() >> 4; cx <= graph.getBoundsMaxX() >> 4; cx++) {
                for (int cz = graph.getBoundsMinZ() >> 4; cz <= graph.getBoundsMaxZ() >> 4; cz++) {
                    LevelChunk chunk = this.level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) {
                        continue;
                    }
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        BlockPos pos = be.getBlockPos();
                        if (mgr.contains(pos) && TowntopiaWater.isSink(be.getBlockState())) {
                            this.sinks.add(pos.immutable());
                        }
                    }
                }
            }
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int x = graph.getBoundsMinX(); x <= graph.getBoundsMaxX(); x++) {
                for (int z = graph.getBoundsMinZ(); z <= graph.getBoundsMaxZ(); z++) {
                    for (int y = graph.getBoundsMinY(); y <= graph.getBoundsMaxY(); y++) {
                        cursor.set(x, y, z);
                        if (TowntopiaWater.isWaterCauldron(this.level.getBlockState(cursor)) && mgr.contains(cursor)) {
                            this.cauldrons.add(cursor.immutable());
                        }
                    }
                }
            }
        }

        /** One drink: a sink first, then a cauldron, then a bottle from storage. False when the village has none. */
        boolean drink() {
            for (BlockPos sink : this.sinks) {
                if (TowntopiaWater.drawSink(this.level, sink)) {
                    return true;
                }
            }
            for (BlockPos cauldron : this.cauldrons) {
                if (TowntopiaWater.drawCauldron(this.level, cauldron)) {
                    return true;
                }
            }
            ItemStack wanted = TowntopiaWater.waterBottle();
            for (StorageBuilding storage : this.storages) {
                for (BlockPos chest : storage.findChestsWithItem(this.level, wanted)) {
                    ItemStack taken = storage.withdrawItemFromChest(this.level, chest, wanted, 1);
                    if (!taken.isEmpty()) {
                        storage.depositItems(this.level, new ItemStack(Items.GLASS_BOTTLE));
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
