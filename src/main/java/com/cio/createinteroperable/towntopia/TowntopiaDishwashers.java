package com.cio.createinteroperable.towntopia;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.EveningActivity;
import com.alex.test.village.brain.LeisureActivity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.WanderActivity;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.HouseBuilding;
import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.cio.createinteroperable.urbandecor.DishwasherTools;
import com.cio.createinteroperable.urbandecor.UrbanDishwasherBlockEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Residents and their house's Urban Decor dishwasher (behind config "Special Integration #TT33").
 *
 * <ul>
 *   <li><b>Load</b> (evening at home, once a day): a resident carrying a tool or weapon with no enchantment that a
 *       cycle can improve ({@link DishwasherTools#enhancement}) takes it to a dishwasher in their house that is
 *       powered, watered, idle and has a free slot, puts it in, switches POWER on if needed and presses START.</li>
 *   <li><b>Collect</b>: once that machine has stopped, the next calm moment at home, or just before leaving for work,
 *       they take the tool back into their pack. The claim (machine, slot, item) is kept in the villager's persistent
 *       data ({@code cio_tt_dish}); it is dropped after {@link #CLAIM_DAYS} days or when the slot no longer holds that
 *       item (a player took it), leaving the machine as it is.</li>
 * </ul>
 */
public final class TowntopiaDishwashers {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA = "cio_tt_dish";
    /** Checks once a second, offset from the lights check so the two never force in the same tick. */
    private static final int CHECK_EVERY = 20;
    private static final int CHECK_OFFSET = 10;
    /** Day-time window for loading: dusk to midnight. */
    private static final long LOAD_FROM = 11000L;
    private static final long LOAD_UNTIL = 18000L;
    private static final long CLAIM_DAYS = 2L;
    private static final long CACHE_TICKS = 200L;
    /** After a collect round starts, don't start another for this long (a machine it can't reach, a full pack). */
    private static final long COLLECT_RETRY_TICKS = 600L;

    private static final Map<java.util.UUID, Long> LAST_COLLECT = new HashMap<>();

    private static final Map<BlockPos, Cached> MACHINES = new HashMap<>();

    private TowntopiaDishwashers() {
    }

    // --- every brain tick ---------------------------------------------------------------------------------------

    public static void tick(VillagerBrain brain, VillagerModel model, VillageManager mgr, ServerLevel level) {
        if (!TowntopiaDoors.active() || model == null || mgr == null) {
            return;
        }
        NpcEntity npc = model.puppet();
        if (npc == null || !npc.isAlive() || npc.isSleeping()) {
            return;
        }
        if (Math.floorMod(level.getGameTime() + npc.getId() * 37L, CHECK_EVERY) != CHECK_OFFSET) {
            return;
        }
        Activity current = brain.currentActivity();
        if (!calm(current)) {
            return;
        }
        Home home = homeOf(model, mgr);
        if (home == null || !home.room().contains(npc.blockPosition())) {
            return;
        }
        Activity next = collectIfDone(npc, home, level, null);
        if (next == null) {
            next = load(npc, home, level);
        }
        if (next != null) {
            brain.forceActivity(next);
        }
    }

    /**
     * From the head of the brain's {@code switchTo}: leaving for work with a finished load waiting, collect it first
     * (then {@code next} is handed back). Null to let {@code next} start as is.
     */
    @Nullable
    public static Activity beforeSwitch(VillagerModel model, Activity next, Activity.Context ctx) {
        if (!TowntopiaDoors.active() || !(next instanceof WorkActivity) || model == null || ctx.mgr() == null) {
            return null;
        }
        NpcEntity npc = ctx.npc();
        if (npc == null || !npc.isAlive() || npc.isSleeping()) {
            return null;
        }
        Home home = homeOf(model, ctx.mgr());
        if (home == null || !home.room().contains(npc.blockPosition())) {
            return null;
        }
        return collectIfDone(npc, home, ctx.level(), next);
    }

    /** Doing nothing much at home: an evening in, leisure, a stroll, or nothing at all. */
    private static boolean calm(@Nullable Activity current) {
        if (current == null || current instanceof LeisureActivity || current instanceof WanderActivity) {
            return true;
        }
        return current instanceof EveningActivity evening && evening.mode() == EveningActivity.Mode.HOME;
    }

    // --- collect ------------------------------------------------------------------------------------------------

    @Nullable
    private static Activity collectIfDone(NpcEntity npc, Home home, ServerLevel level, @Nullable Activity after) {
        Claim claim = claimOf(npc);
        if (claim == null) {
            return null;
        }
        long today = day(level);
        UrbanDishwasherBlockEntity machine = machineAt(level, claim.pos());
        if (machine == null || today - claim.day() > CLAIM_DAYS || !claim.matches(machine.getItem(claim.slot()))) {
            LOGGER.info("[tt33] {} dishwasher claim at {} dropped ({})", npc.getNpcId(), claim.pos(),
                machine == null ? "no machine" : today - claim.day() > CLAIM_DAYS ? "too old" : "tool gone");
            clearClaim(npc);
            return null;
        }
        if (machine.isRunning()) {
            return null;
        }
        Long last = LAST_COLLECT.get(npc.getNpcId());
        if (last != null && level.getGameTime() - last < COLLECT_RETRY_TICKS) {
            return null;
        }
        BlockPos stand = standFor(home.room(), claim.pos(), level.getBlockState(claim.pos()));
        if (stand == null) {
            return null;
        }
        if (npc.getInventory().capacityFor(machine.getItem(claim.slot())) <= 0) {
            LOGGER.info("[tt33] {} dishwasher done at {}, but the pack is full", npc.getNpcId(), claim.pos());
            return null;
        }
        LAST_COLLECT.put(npc.getNpcId(), level.getGameTime());
        LOGGER.info("[tt33] {} dishwasher done at {}: collecting{}", npc.getNpcId(), claim.pos(),
            after == null ? "" : " before " + after.name());
        return DishwasherActivity.collect(home.house(), claim.pos(), stand, claim.slot(), after);
    }

    // --- load ---------------------------------------------------------------------------------------------------

    @Nullable
    private static Activity load(NpcEntity npc, Home home, ServerLevel level) {
        long time = level.getDayTime() % 24000L;
        if (time < LOAD_FROM || time >= LOAD_UNTIL) {
            return null;
        }
        CompoundTag data = npc.getPersistentData().getCompound(DATA);
        if (data.getLong("loadDay") == day(level) + 1) { // stored +1 so a missing tag (0) never matches day 0
            return null;
        }
        int slot = toolSlot(npc, level);
        if (slot < 0) {
            return null;
        }
        for (BlockPos pos : machinesOf(home, level)) {
            UrbanDishwasherBlockEntity machine = machineAt(level, pos);
            if (machine == null || !machine.couldRunCycle() || machine.freeSlot() < 0) {
                continue;
            }
            BlockPos stand = standFor(home.room(), pos, level.getBlockState(pos));
            if (stand == null) {
                continue;
            }
            markLoadDay(npc, level);
            LOGGER.info("[tt33] {} taking {} to the dishwasher at {}", npc.getNpcId(),
                npc.getInventory().getSlot(slot).getHoverName().getString(), pos);
            return DishwasherActivity.load(home.house(), pos, stand, slot);
        }
        return null;
    }

    /** A pack slot holding a usable tool or weapon with no enchantment at all that a cycle would improve, or -1. */
    static int toolSlot(NpcEntity npc, ServerLevel level) {
        InventoryManager inv = npc.getInventory();
        ItemStack[] slots = inv.getSlots();
        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = slots[i];
            if (isCandidate(level, stack) && inv.mayUse(stack)) {
                return i;
            }
        }
        return -1;
    }

    static boolean isCandidate(ServerLevel level, ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() == 1 && DishwasherTools.isToolOrWeapon(stack) && !stack.isEnchanted()
            && DishwasherTools.enhancement(level.registryAccess(), stack) != null;
    }

    // --- machines -----------------------------------------------------------------------------------------------

    @Nullable
    static UrbanDishwasherBlockEntity machineAt(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof UrbanDishwasherBlockEntity machine ? machine : null;
    }

    /** Dishwashers on the room's tiles or the ring around them, up to 1 above floor level; cached per house. */
    private static List<BlockPos> machinesOf(Home home, ServerLevel level) {
        BlockPos key = home.house().getDoorPos() != null ? home.house().getDoorPos() : home.room().iterator().next();
        long now = level.getGameTime();
        Cached cached = MACHINES.get(key);
        if (cached == null || now - cached.time() > CACHE_TICKS || cached.level() != level) {
            if (MACHINES.size() > 512) {
                MACHINES.clear();
            }
            List<BlockPos> found = new ArrayList<>();
            Set<BlockPos> seen = new HashSet<>();
            for (BlockPos tile : home.room()) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dy = 0; dy <= 1; dy++) {
                            BlockPos at = tile.offset(dx, dy, dz);
                            if (seen.add(at) && machineAt(level, at) != null) {
                                found.add(at.immutable());
                            }
                        }
                    }
                }
            }
            found.sort(Comparator.comparingDouble(p -> p.distSqr(key)));
            cached = new Cached(level, now, found);
            MACHINES.put(key.immutable(), cached);
        }
        return cached.machines();
    }

    /** The room tile in front of the door (FACING), else the nearest room tile within 2.5 blocks across, 1 down to 1 up. */
    @Nullable
    static BlockPos standFor(Set<BlockPos> room, BlockPos machine, BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            for (int dy = 0; dy >= -1; dy--) {
                BlockPos tile = machine.relative(front).above(dy);
                if (room.contains(tile)) {
                    return tile;
                }
            }
        }
        BlockPos best = null;
        double bestDist = 6.25;
        for (BlockPos tile : room) {
            int dy = machine.getY() - tile.getY();
            if (dy < -1 || dy > 1) {
                continue;
            }
            double dx = tile.getX() - machine.getX();
            double dz = tile.getZ() - machine.getZ();
            double d = dx * dx + dz * dz;
            if (d > 0 && d <= bestDist) {
                bestDist = d;
                best = tile;
            }
        }
        return best;
    }

    // --- bookkeeping (entity persistent data) ---------------------------------------------------------------------

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static void markLoadDay(NpcEntity npc, ServerLevel level) {
        CompoundTag data = npc.getPersistentData().getCompound(DATA);
        data.putLong("loadDay", day(level) + 1);
        npc.getPersistentData().put(DATA, data);
    }

    /** The tool is in the machine: remember where, to fetch it back once the cycle is over. */
    static void setClaim(NpcEntity npc, ServerLevel level, BlockPos pos, int slot, ItemStack stack) {
        CompoundTag data = npc.getPersistentData().getCompound(DATA);
        CompoundTag claim = new CompoundTag();
        claim.put("pos", NbtUtils.writeBlockPos(pos));
        claim.putInt("slot", slot);
        claim.putString("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        claim.putLong("day", day(level));
        data.put("claim", claim);
        npc.getPersistentData().put(DATA, data);
    }

    static void clearClaim(NpcEntity npc) {
        CompoundTag data = npc.getPersistentData().getCompound(DATA);
        data.remove("claim");
        npc.getPersistentData().put(DATA, data);
    }

    @Nullable
    private static Claim claimOf(NpcEntity npc) {
        CompoundTag data = npc.getPersistentData().getCompound(DATA);
        if (!data.contains("claim")) {
            return null;
        }
        CompoundTag claim = data.getCompound("claim");
        BlockPos pos = NbtUtils.readBlockPos(claim, "pos").orElse(null);
        return pos == null ? null : new Claim(pos, claim.getInt("slot"), claim.getString("item"), claim.getLong("day"));
    }

    @Nullable
    private static Home homeOf(VillagerModel model, VillageManager mgr) {
        Building house = mgr.getAssignedBedBuilding(model.npcId);
        if (!(house instanceof HouseBuilding) || !house.isValid()) {
            return null;
        }
        Set<BlockPos> room = house.getNavMeshBlocks();
        return room == null || room.isEmpty() ? null : new Home(house, room);
    }

    private record Home(Building house, Set<BlockPos> room) {
    }

    private record Cached(ServerLevel level, long time, List<BlockPos> machines) {
    }

    private record Claim(BlockPos pos, int slot, String item, long day) {
        boolean matches(ItemStack stack) {
            return !stack.isEmpty() && this.item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        }
    }
}
