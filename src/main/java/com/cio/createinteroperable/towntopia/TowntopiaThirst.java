package com.cio.createinteroperable.towntopia;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ConverseActivity;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.FleeActivity;
import com.alex.test.village.brain.ShelterActivity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.compat.TowntopiaWater;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Thirst as a second need next to TownTopia's hunger (behind config "Special Integration #TT34", off by default).
 *
 * <p><b>The stat.</b> 0-100 on {@code VillagerStats} ({@link ThirstStat}, saved as {@code cio_thirst}). It falls
 * {@link #DRAIN_AWAKE} a tick awake, {@link #DRAIN_ASLEEP} asleep, and work dries more ({@link #EXERTION_FACTOR} times the
 * hunger it costs). Below {@link #MISERABLE} an awake villager loses wellbeing every tick, so TownTopia's own sadness
 * and work drive follow.
 *
 * <p><b>Where it drinks</b>, in this order (the first that exists wins; a sink always beats open water):
 * <ol>
 *   <li>a filled Refurbished kitchen sink or basin within {@link #RADIUS} blocks, standing in front of it facing it;</li>
 *   <li>a vanilla water cauldron;</li>
 *   <li>a water bottle it carries;</li>
 *   <li>water bottles in a storage building (it goes and fetches them, then drinks);</li>
 *   <li>only when {@link #DESPERATE}: a water source block, bent down to it (the planting animation) and then the eating
 *       animation. The source is not used up.</li>
 * </ol>
 * One drink is 250 mB (see {@link TowntopiaWater}) and gives {@link #PER_DRINK}; it drinks up to {@link #TARGET}. The
 * eating animation is reused with a water bottle in the hand and the vanilla drinking sound ({@link DrinkActivity}).
 *
 * <p><b>When.</b> Checked once a second per villager once it is at or under {@link #LOW}: never while asleep, fleeing,
 * sheltering, in a conversation or already drinking; work is left alone until {@link #CRITICAL}.
 *
 * <p>Not done: the offline-village simulation does not know about thirst, there is no thought bubble, and nobody stocks
 * water yet (the player does).
 */
public final class TowntopiaThirst {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final float EXERTION_FACTOR = 1.2F;
    public static final float PER_DRINK = 25.0F;
    private static final float DRAIN_AWAKE = 0.0065F;
    private static final float DRAIN_ASLEEP = 0.0012F;
    private static final float MISERABLE = 25.0F;
    private static final float MISERABLE_WELLBEING_PER_TICK = 0.01F;
    public static final float LOW = 55.0F;
    public static final float CRITICAL = 25.0F;
    public static final float DESPERATE = 12.0F;
    public static final float TARGET = 85.0F;
    private static final int CHECK_EVERY = 20;
    private static final int RADIUS = 20;
    private static final int SOURCE_RADIUS = 16;
    private static final long FETCH_COOLDOWN = 600L;
    /** The thirsty bubble shows under this, for 70 ticks, again every 600-1100 ticks while it lasts. */
    private static final float BUBBLE_BELOW = 40.0F;
    private static final int BUBBLE_TICKS = 70;
    private static final Map<UUID, Long> BUBBLE_AT = new HashMap<>();

    private static final Map<UUID, Long> FETCH_AT = new HashMap<>();

    private TowntopiaThirst() {
    }

    public static boolean enabled() {
        return CIOConfig.SPEC.isLoaded() && CIOConfig.SPECIAL_INTEGRATION_TT34.get();
    }

    public static float thirst(VillagerBrain brain) {
        return stat(brain).cio$thirst();
    }

    static ThirstStat stat(VillagerBrain brain) {
        return (ThirstStat) (Object) brain.needs();
    }

    // --- every brain tick -----------------------------------------------------------------------------------------

    public static void tick(VillagerBrain brain, VillagerModel model, VillageManager mgr, ServerLevel level) {
        if (!enabled() || model == null || mgr == null) {
            return;
        }
        NpcEntity npc = model.puppet();
        if (npc == null || !npc.isAlive()) {
            return;
        }
        ThirstStat stat = stat(brain);
        long now = level.getGameTime();
        long dt = stat.cio$lastDrain() == 0L ? 1L : Math.max(1L, Math.min(100L, now - stat.cio$lastDrain()));
        stat.cio$setLastDrain(now);
        boolean asleep = npc.isSleeping();
        stat.cio$setThirst(stat.cio$thirst() - dt * (asleep ? DRAIN_ASLEEP : DRAIN_AWAKE));
        if (!asleep && stat.cio$thirst() < MISERABLE) {
            brain.needs().addWellbeing(-MISERABLE_WELLBEING_PER_TICK * dt);
        }
        if (Math.floorMod(now + npc.getId() * 7L, 20) == 0) {
            for (net.minecraft.server.level.ServerPlayer player : level.players()) {
                if (player.containerMenu instanceof com.alex.test.ui.VillagerMenu menu && menu.getVillagerId() == npc.getId()) {
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new ThirstGaugePacket(npc.getId(), Math.round(stat.cio$thirst())));
                }
            }
        }
        if (!asleep && stat.cio$thirst() < BUBBLE_BELOW && TowntopiaLightIcons.THIRSTY != null) {
            Long next = BUBBLE_AT.get(npc.getNpcId());
            if (next == null || now >= next) {
                BUBBLE_AT.put(npc.getNpcId(), now + 600L + npc.getRandom().nextInt(500));
                brain.showIcon(TowntopiaLightIcons.THIRSTY, BUBBLE_TICKS, level);
            }
        }
        if (asleep || stat.cio$thirst() > LOW || Math.floorMod(now + npc.getId() * 13L, CHECK_EVERY) != 0) {
            return;
        }
        Activity current = brain.currentActivity();
        if (!mayInterrupt(current, stat.cio$thirst())) {
            return;
        }
        seek(brain, npc, mgr, level, stat.cio$thirst());
    }

    private static boolean mayInterrupt(@Nullable Activity current, float thirst) {
        if (current instanceof DrinkActivity || current instanceof FleeActivity || current instanceof ShelterActivity
            || current instanceof ConverseActivity || current instanceof LightSwitchActivity) {
            return false;
        }
        if (current != null && "fetch_water".equals(current.name())) {
            return false;
        }
        // Hunger in progress (eating, fetching food, the pre-rest top-up) is let finish: TownTopia's hunger override
        // and this check used to take turns cutting each other off, so neither need was ever met (Roofino 2026-12-06).
        if (current != null && isHungerActivity(current)) {
            return false;
        }
        return !(current instanceof WorkActivity) || thirst <= CRITICAL;
    }

    /** TownTopia's own hunger activities, by name ({@code EatActivity}, {@code FetchFoodActivity}, {@code PreTaskHungerActivity}). */
    public static boolean isHungerActivity(Activity activity) {
        String name = activity.name();
        return "eat".equals(name) || "fetch_food".equals(name) || "pre_task_hunger".equals(name);
    }

    /** A drink (or the trip for stored bottles) under way; TownTopia's hunger override waits for it. */
    public static boolean isDrinking(@Nullable Activity activity) {
        return activity instanceof DrinkActivity || activity != null && "fetch_water".equals(activity.name());
    }

    // --- choosing where to drink -----------------------------------------------------------------------------------

    private static void seek(VillagerBrain brain, NpcEntity npc, VillageManager mgr, ServerLevel level, float thirst) {
        NavGraph graph = mgr.getGraph();
        if (graph == null) {
            return;
        }
        Spot spot = findFixture(npc, mgr, graph, level);
        if (spot != null) {
            LOGGER.info("[tt34] {} thirst {} -> {} at {}", npc.getNpcId(), (int) thirst, spot.kind, spot.target);
            brain.forceActivity(new DrinkActivity(spot.kind, spot.target, spot.stand));
            return;
        }
        if (carriedBottleSlot(npc) >= 0) {
            LOGGER.info("[tt34] {} thirst {} -> carried water bottle", npc.getNpcId(), (int) thirst);
            brain.forceActivity(new DrinkActivity(DrinkActivity.Kind.BOTTLE, null, null));
            return;
        }
        long now = level.getGameTime();
        Long last = FETCH_AT.get(npc.getNpcId());
        if ((last == null || now - last >= FETCH_COOLDOWN) && storedBottles(mgr, level)) {
            FETCH_AT.put(npc.getNpcId(), now);
            LOGGER.info("[tt34] {} thirst {} -> fetching water bottles from storage", npc.getNpcId(), (int) thirst);
            brain.forceActivity(FetchFromStorageActivity.forItem(TowntopiaWater.waterBottle(), 4, "fetch_water"));
            return;
        }
        if (thirst <= DESPERATE) {
            Spot source = findSource(npc, mgr, graph, level);
            if (source != null) {
                LOGGER.info("[tt34] {} desperate ({}): water source at {}", npc.getNpcId(), (int) thirst, source.target);
                brain.forceActivity(new DrinkActivity(DrinkActivity.Kind.SOURCE, source.target, source.stand));
            }
        }
    }

    /** A filled sink or basin, else a water cauldron, whichever is nearest within its kind; null when none is reachable. */
    @Nullable
    private static Spot findFixture(NpcEntity npc, VillageManager mgr, NavGraph graph, ServerLevel level) {
        BlockPos me = npc.blockPosition();
        Spot bestSink = null;
        Spot bestCauldron = null;
        double sinkDist = Double.MAX_VALUE;
        double cauldronDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = me.getY() - 3; y <= me.getY() + 3; y++) {
            for (int x = me.getX() - RADIUS; x <= me.getX() + RADIUS; x++) {
                for (int z = me.getZ() - RADIUS; z <= me.getZ() + RADIUS; z++) {
                    cursor.set(x, y, z);
                    double d = cursor.distSqr(me);
                    if (d > RADIUS * RADIUS || !level.isLoaded(cursor) || !mgr.contains(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    if (TowntopiaWater.isSink(state)) {
                        if (d < sinkDist && TowntopiaWater.sinkMb(level, cursor) >= TowntopiaWater.DRINK_MB) {
                            BlockPos stand = standBeside(graph, cursor, frontOf(state), false);
                            if (stand != null) {
                                sinkDist = d;
                                bestSink = new Spot(DrinkActivity.Kind.SINK, cursor.immutable(), stand);
                            }
                        }
                    } else if (bestSink == null && d < cauldronDist && TowntopiaWater.isWaterCauldron(state)
                        && TowntopiaWater.cauldronMb(level, cursor) >= TowntopiaWater.DRINK_MB) {
                        BlockPos stand = standBeside(graph, cursor, Direction.SOUTH, false);
                        if (stand != null) {
                            cauldronDist = d;
                            bestCauldron = new Spot(DrinkActivity.Kind.CAULDRON, cursor.immutable(), stand);
                        }
                    }
                }
            }
        }
        return bestSink != null ? bestSink : bestCauldron;
    }

    /** The nearest water source block with a walkable tile beside it. */
    @Nullable
    private static Spot findSource(NpcEntity npc, VillageManager mgr, NavGraph graph, ServerLevel level) {
        BlockPos me = npc.blockPosition();
        Spot best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = me.getY() - 4; y <= me.getY() + 2; y++) {
            for (int x = me.getX() - SOURCE_RADIUS; x <= me.getX() + SOURCE_RADIUS; x++) {
                for (int z = me.getZ() - SOURCE_RADIUS; z <= me.getZ() + SOURCE_RADIUS; z++) {
                    cursor.set(x, y, z);
                    double d = cursor.distSqr(me);
                    if (d >= bestDist || d > SOURCE_RADIUS * SOURCE_RADIUS || !level.isLoaded(cursor)
                        || !mgr.contains(cursor) || !TowntopiaWater.isWaterSource(level, cursor)) {
                        continue;
                    }
                    BlockPos stand = standBeside(graph, cursor, Direction.SOUTH, true);
                    if (stand != null) {
                        bestDist = d;
                        best = new Spot(DrinkActivity.Kind.SOURCE, cursor.immutable(), stand);
                    }
                }
            }
        }
        return best;
    }

    /**
     * A walkable tile next to {@code target}: {@code front} first, then the other sides. For open water the tile is
     * the shore beside the source, one block higher than it or level with it.
     */
    @Nullable
    private static BlockPos standBeside(NavGraph graph, BlockPos target, Direction front, boolean shore) {
        Direction[] order = {front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite()};
        for (Direction side : order) {
            BlockPos tile = target.relative(side);
            for (int dy : shore ? new int[]{1, 0} : new int[]{0}) {
                BlockPos at = tile.above(dy);
                NavNode node = graph.nodeAt(at.getX(), at.getY(), at.getZ());
                if (node != null && node.isRoutable()) {
                    return at;
                }
            }
        }
        return null;
    }

    private static Direction frontOf(BlockState state) {
        // A Refurbished block's HORIZONTAL_FACING is the way its placer looked; its front is the other way.
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
            ? state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite() : Direction.SOUTH;
    }

    // --- bottles ---------------------------------------------------------------------------------------------------

    static int carriedBottleSlot(NpcEntity npc) {
        InventoryManager inv = npc.getInventory();
        ItemStack[] slots = inv.getSlots();
        for (int i = 0; i < slots.length; i++) {
            if (TowntopiaWater.isWaterBottle(slots[i]) && inv.mayUse(slots[i])) {
                return i;
            }
        }
        return -1;
    }

    private static boolean storedBottles(VillageManager mgr, ServerLevel level) {
        ItemStack wanted = TowntopiaWater.waterBottle();
        for (Building building : mgr.getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) {
                for (BlockPos chest : storage.findChestsWithItem(level, wanted)) {
                    if (!storage.peekItemFromChest(level, chest, wanted).isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private record Spot(DrinkActivity.Kind kind, BlockPos target, BlockPos stand) {
    }
}
