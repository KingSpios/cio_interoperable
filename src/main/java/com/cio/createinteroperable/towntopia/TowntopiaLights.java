package com.cio.createinteroperable.towntopia;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.AdmireTownActivity;
import com.alex.test.village.brain.CampfireActivity;
import com.alex.test.village.brain.ConverseActivity;
import com.alex.test.village.brain.EveningActivity;
import com.alex.test.village.brain.FleeActivity;
import com.alex.test.village.brain.LeisureActivity;
import com.alex.test.village.brain.LibraryActivity;
import com.alex.test.village.brain.ShelterActivity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.HouseBuilding;
import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.cio.createinteroperable.compat.TowntopiaHouseLights;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Residents and their house lights (behind config "Special Integration #TT33"). Only villagers whose bed is in a
 * {@code HouseBuilding} take part, and only for switches in or around that house ({@link TowntopiaHouseLights}).
 *
 * <ul>
 *   <li><b>Arriving home</b> (first tick sample on a room tile after being off them): if the house is dark, turning
 *       the lights on is the first thing they do, pre-empting anything but fleeing / sheltering.</li>
 *   <li><b>While home</b> (once a second): the house dark and switches left to try, they try them first (over
 *       eating or an evening in; not over danger, a conversation or work); lit at night, the once-a-day "safe at
 *       home" reward.</li>
 *   <li><b>Leaving</b> ({@link #beforeSwitch}: the brain is about to start work or an outing while the villager is
 *       inside): if lights are on and nobody else awake is inside, switching them off is the last thing they do
 *       before going.</li>
 * </ul>
 */
public final class TowntopiaLights {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Arrival is sampled every 5 ticks (cheap: a set lookup). */
    private static final int ARRIVAL_EVERY = 5;
    /** While home, a status line in latest.log every 30 s (diagnostics for playtests). */
    private static final int STATUS_EVERY = 600;
    /** The calm check runs once a second (home checks). */
    private static final int CHECK_EVERY = 20;
    private static final long SWITCH_CACHE_TICKS = 200L;
    /** After a lights-off round, don't start another for this long (a switch it couldn't reach stays on). */
    private static final long OFF_RETRY_TICKS = 600L;
    private static final float REWARD = 10.0F;
    private static final int BUBBLE_TICKS = 70;

    private static final Map<BlockPos, CachedSwitches> SWITCHES = new HashMap<>();
    private static final Map<UUID, Boolean> INSIDE = new HashMap<>();
    private static final Map<UUID, Long> LAST_OFF = new HashMap<>();

    private TowntopiaLights() {
    }

    // --- every brain tick ---------------------------------------------------------------------------------------

    public static void tick(VillagerBrain brain, VillagerModel model, VillageManager mgr, ServerLevel level) {
        if (!TowntopiaDoors.active() || model == null || mgr == null) {
            return;
        }
        NpcEntity npc = model.puppet();
        if (npc == null || !npc.isAlive()) {
            return;
        }
        long phase = level.getGameTime() + npc.getId() * 37L;
        if (Math.floorMod(phase, ARRIVAL_EVERY) != 0) {
            return;
        }
        Home home = homeOf(model, mgr);
        if (home == null) {
            INSIDE.remove(model.npcId);
            return;
        }
        boolean inside = home.room().contains(npc.blockPosition());
        Boolean was = INSIDE.put(model.npcId, inside);
        if (!inside || npc.isSleeping()) {
            return;
        }
        Activity current = brain.currentActivity();
        if (Math.floorMod(phase, STATUS_EVERY) == 0) {
            LOGGER.info("[tt33] {} home status: dark {} of {} tiles, {} switch(es) ({} on), doing {}", npc.getNpcId(),
                TowntopiaHouseLights.darkTiles(level, home.room()), home.room().size(), switchesOf(home, level).size(),
                switchesOf(home, level).stream().filter(p -> (level.isLoaded(p) && TowntopiaHouseLights.isOn(level.getBlockState(p)))).count(),
                current == null ? "nothing" : current.name());
        }
        if (current instanceof LightSwitchActivity) {
            return;
        }
        if (Boolean.FALSE.equals(was)) {
            arrived(brain, npc, home, current, level);
            return;
        }
        if (Math.floorMod(phase, CHECK_EVERY) == 0) {
            whileHome(brain, npc, home, current, level);
        }
    }

    /** Just stepped onto a room tile: a dark house gets its lights on before anything else. */
    private static void arrived(VillagerBrain brain, NpcEntity npc, Home home, @Nullable Activity current,
                                ServerLevel level) {
        if (current instanceof FleeActivity || current instanceof ShelterActivity) {
            return;
        }
        int dark = TowntopiaHouseLights.darkTiles(level, home.room());
        if (dark == 0) {
            return;
        }
        List<BlockPos> todo = switchesToTurnOn(npc, home, level);
        if (todo.isEmpty()) {
            LOGGER.info("[tt33] {} arrived home dark ({} tiles), no switch to try", npc.getNpcId(), dark);
            return;
        }
        LOGGER.info("[tt33] {} arrived home dark ({} tiles): lights first, {} switch(es)", npc.getNpcId(), dark,
            todo.size());
        brain.forceActivity(LightSwitchActivity.on(home.house(), todo));
    }

    /**
     * Already home, once a second. The house turning dark (dusk, a lamp failing) puts the lights first again, even
     * over eating or an evening at home (user, 0.1.373 playtest: "sits at a chair and eats with the lights off").
     * Only danger, a conversation in progress and work are left alone. The lit-at-night reward needs nothing.
     */
    private static void whileHome(VillagerBrain brain, NpcEntity npc, Home home, @Nullable Activity current,
                                  ServerLevel level) {
        if (current instanceof FleeActivity || current instanceof ShelterActivity
            || current instanceof ConverseActivity || current instanceof WorkActivity) {
            return;
        }
        List<BlockPos> switches = switchesOf(home, level);
        if (switches.isEmpty()) {
            return;
        }
        int dark = TowntopiaHouseLights.darkTiles(level, home.room());
        if (dark == 0) {
            if (isNight(level) && !TowntopiaHouseLights.boostedToday(npc, level)) {
                LOGGER.info("[tt33] {} home lit at night: reward", npc.getNpcId());
                reward(brain, npc, level);
            }
            return;
        }
        List<BlockPos> todo = switchesToTurnOn(npc, home, level);
        if (todo.isEmpty()) {
            LOGGER.info("[tt33] {} home dark ({} tiles), {} switch(es) all on or tried this trip", npc.getNpcId(),
                dark, switches.size());
            return;
        }
        LOGGER.info("[tt33] {} home dark ({} tiles): trying {} switch(es)", npc.getNpcId(), dark, todo.size());
        brain.forceActivity(LightSwitchActivity.on(home.house(), todo));
    }

    // --- the brain is about to switch activity --------------------------------------------------------------------

    /**
     * Called from the head of the brain's {@code switchTo}. Returns a lights-off round to run first (it hands
     * {@code next} back when done), or null to let {@code next} start as is.
     */
    @Nullable
    public static Activity beforeSwitch(VillagerBrain brain, VillagerModel model, Activity next,
                                        Activity.Context ctx) {
        if (!TowntopiaDoors.active() || next instanceof LightSwitchActivity || !leavesHome(next) || model == null) {
            return null;
        }
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (npc == null || !npc.isAlive() || npc.isSleeping()) {
            return null;
        }
        Home home = homeOf(model, ctx.mgr());
        if (home == null || !home.room().contains(npc.blockPosition())) {
            return null;
        }
        Long lastOff = LAST_OFF.get(model.npcId);
        if (lastOff != null && level.getGameTime() - lastOff < OFF_RETRY_TICKS) {
            return null;
        }
        List<BlockPos> on = new ArrayList<>();
        for (BlockPos sw : switchesOf(home, level)) {
            if ((level.isLoaded(sw) && TowntopiaHouseLights.isOn(level.getBlockState(sw)))) {
                on.add(sw);
            }
        }
        if (on.isEmpty()) {
            return null;
        }
        if (someoneElseAwake(npc, home, level)) {
            LOGGER.info("[tt33] {} leaving for {}: lights stay on, someone is still home", npc.getNpcId(), next.name());
            return null;
        }
        BlockPos door = home.house().getDoorPos() != null ? home.house().getDoorPos() : npc.blockPosition();
        on.sort(Comparator.comparingDouble((BlockPos p) -> p.distSqr(door)).reversed());
        LAST_OFF.put(model.npcId, level.getGameTime());
        LOGGER.info("[tt33] {} leaving for {}: lights off first, {} switch(es)", npc.getNpcId(), next.name(), on.size());
        return LightSwitchActivity.off(home.house(), on, next);
    }

    /** Work or an evening out (tavern, visit). Anything that may stay at home doesn't count. */
    private static boolean leavesHome(Activity next) {
        if (next instanceof EveningActivity evening) {
            return evening.mode() != EveningActivity.Mode.HOME;
        }
        // Work only: leisure (and the rest) often happens at home - a chair, the table (0.1.374 playtest: lights
        // switched off under the player's hands as the teacher flipped between evening_home and leisure).
        return next instanceof WorkActivity;
    }

    private static boolean someoneElseAwake(NpcEntity self, Home home, ServerLevel level) {
        AABB box = null;
        for (BlockPos tile : home.room()) {
            AABB cell = new AABB(tile);
            box = box == null ? cell : box.minmax(cell);
        }
        if (box == null) {
            return false;
        }
        AABB area = box.inflate(1.0, 2.0, 1.0);
        for (Player player : level.getEntitiesOfClass(Player.class, area)) {
            if (player.isAlive() && !player.isSpectator()) {
                return true; // a player in or at the house: never switch the lights off on them
            }
        }
        for (NpcEntity other : level.getEntitiesOfClass(NpcEntity.class, area)) {
            if (other != self && other.isAlive() && !other.isSleeping()
                && home.room().contains(other.blockPosition())) {
                return true;
            }
        }
        return false;
    }

    // --- shared ---------------------------------------------------------------------------------------------------

    @Nullable
    private static Home homeOf(VillagerModel model, VillageManager mgr) {
        Building house = mgr.getAssignedBedBuilding(model.npcId);
        if (!(house instanceof HouseBuilding) || !house.isValid()) {
            return null;
        }
        Set<BlockPos> room = house.getNavMeshBlocks();
        return room == null || room.isEmpty() ? null : new Home(house, room);
    }

    /** Switches that are off and not yet tried this trip, nearest to the villager first. */
    private static List<BlockPos> switchesToTurnOn(NpcEntity npc, Home home, ServerLevel level) {
        List<BlockPos> todo = new ArrayList<>();
        for (BlockPos sw : switchesOf(home, level)) {
            if (!TowntopiaHouseLights.triedToday(npc, level, sw)
                && level.isLoaded(sw) && !TowntopiaHouseLights.isOn(level.getBlockState(sw))) {
                todo.add(sw);
            }
        }
        BlockPos from = npc.blockPosition();
        todo.sort(Comparator.comparingDouble(p -> p.distSqr(from)));
        return todo;
    }

    private static List<BlockPos> switchesOf(Home home, ServerLevel level) {
        BlockPos key = home.house().getDoorPos();
        if (key == null) {
            if (home.room().isEmpty()) {
                return List.of();
            }
            key = home.room().iterator().next();
        }
        long now = level.getGameTime();
        CachedSwitches cached = SWITCHES.get(key);
        if (cached == null || now - cached.time() > SWITCH_CACHE_TICKS || cached.level() != level) {
            if (SWITCHES.size() > 512) {
                SWITCHES.clear();
            }
            cached = new CachedSwitches(level, now, TowntopiaHouseLights.switches(level, home.room(), key));
            SWITCHES.put(key.immutable(), cached);
        }
        return cached.switches();
    }

    private static boolean isNight(ServerLevel level) {
        long time = level.getDayTime() % 24000L;
        return time >= 12000L;
    }

    static void showDark(Activity.Context ctx) {
        if (TowntopiaLightIcons.DARK != null) {
            ctx.brain().showIcon(TowntopiaLightIcons.DARK, BUBBLE_TICKS, ctx.level());
        }
    }

    static void reward(Activity.Context ctx) {
        reward(ctx.brain(), ctx.npc(), ctx.level());
    }

    /** +10 wellbeing once a day, the lightning-bolt thought and the LIGHTS memory. */
    private static void reward(VillagerBrain brain, NpcEntity npc, ServerLevel level) {
        if (!TowntopiaHouseLights.boostedToday(npc, level)) {
            TowntopiaHouseLights.markBoosted(npc, level);
            brain.needs().addWellbeing(REWARD);
        }
        if (TowntopiaLightIcons.LIGHTS_TOPIC != null) {
            brain.remember(TowntopiaLightIcons.LIGHTS_TOPIC, level);
        }
        if (TowntopiaLightIcons.LIGHTS != null) {
            brain.showIcon(TowntopiaLightIcons.LIGHTS, BUBBLE_TICKS, level);
        }
    }

    private record Home(Building house, Set<BlockPos> room) {
    }

    private record CachedSwitches(ServerLevel level, long time, List<BlockPos> switches) {
    }
}
