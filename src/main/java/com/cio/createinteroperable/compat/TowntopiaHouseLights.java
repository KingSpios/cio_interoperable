package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.grid.ApplianceNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Light and light-switch facts about a TownTopia house, for the "villagers switch the lights on" behaviour
 * ({@code towntopia.TowntopiaLights}). Vanilla + CIO types only.
 *
 * <p>Switches handled (user, 2026-11-19): Refurbished Furniture's light / dark lightswitch (its {@code ENABLED} is
 * the lever, its {@code POWERED} says the electricity network reaches it), CIO's Iden "Electric" switches and levers
 * (their {@code POWERED} is the closed contacts, {@link ApplianceNode#appliancePowered()} the network), Power
 * Grid's LV Switch ({@code open}) and Electro Energetics' Cut Off Switch ({@code closed}). All matched by registry
 * id and property name, so none of those mods is needed at compile time.</p>
 *
 * <p>"Dark": any tile of the house's nav mesh (feet height) whose current light ({@code getMaxLocalRawBrightness},
 * daylight included) is below 8 &mdash; that also covers every tile where monsters may spawn.</p>
 */
public final class TowntopiaHouseLights {

    public static final int DARK_BELOW = 8;
    /** Switches are wall-mounted: look this many blocks above each room tile, and one cell into the walls. */
    private static final int HEIGHT = 3;
    private static final String TAG = "cio_tt_lights";
    private static final String DAY = "day";
    private static final String TRIED = "tried";
    private static final String BOOST_DAY = "boost_day";

    private TowntopiaHouseLights() {
    }

    public static long day(Level level) {
        return level.getDayTime() / 24000L;
    }

    /** Number of dark tiles in the room (0 = lit). */
    public static int darkTiles(Level level, Collection<BlockPos> room) {
        int dark = 0;
        for (BlockPos tile : room) {
            if (level.isLoaded(tile) && level.getMaxLocalRawBrightness(tile) < DARK_BELOW) {
                dark++;
            }
        }
        return dark;
    }

    /** Every usable switch in the room's columns and its wall ring, nearest to {@code from} first. */
    public static List<BlockPos> switches(Level level, Collection<BlockPos> room, BlockPos from) {
        List<BlockPos> found = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos tile : room) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 0; dy <= HEIGHT; dy++) {
                        BlockPos at = tile.offset(dx, dy, dz);
                        if (seen.add(at) && level.isLoaded(at) && isSwitch(level.getBlockState(at))) {
                            found.add(at.immutable());
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(p -> p.distSqr(from)));
        return found;
    }

    public static boolean isSwitch(BlockState state) {
        return isRefurbished(state) || isIdenLight(state) || isPgLv(state) || isCeeCutOff(state);
    }

    /** Power Grid's LV Switch: {@code open} = contacts open (off). */
    private static boolean isPgLv(BlockState state) {
        return is(state, "powergrid", "lv_switch") && state.hasProperty(BlockStateProperties.OPEN);
    }

    /** Electro Energetics' Cut Off Switch: its own {@code closed} property (on). */
    private static boolean isCeeCutOff(BlockState state) {
        return is(state, "electroenergetics", "cut_off_switch") && closedProperty(state) != null;
    }

    private static boolean is(BlockState state, String namespace, String path) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return namespace.equals(id.getNamespace()) && path.equals(id.getPath());
    }

    @Nullable
    private static BooleanProperty closedProperty(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if ("closed".equals(property.getName()) && property instanceof BooleanProperty bool) {
                return bool;
            }
        }
        return null;
    }

    /**
     * Whether the switch reports its own network power. Refurbished and Iden switches do; the PG LV and CEE Cut
     * Off switches have no such flag (the circuit solver holds it), so for them the caller judges by the house
     * getting brighter after the flip.
     */
    public static boolean reportsPower(BlockState state) {
        return isRefurbished(state) || isIdenLight(state);
    }

    private static boolean isRefurbished(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return "refurbished_furniture".equals(id.getNamespace()) && id.getPath().endsWith("lightswitch")
            && state.hasProperty(BlockStateProperties.ENABLED);
    }

    /**
     * CIO's Iden "Electric" twins that stay where they are put: the Light / Power / Valve Switches, the Heavy /
     * Emergency / Blast Levers and the Core Lever Control Panel (user, 2026-11-19: "the Electric Switch is what
     * really matters"). The buttons spring back, so they can't keep lights on and are left out.
     */
    private static boolean isIdenLight(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        return CreateInteroperable.ID.equals(id.getNamespace()) && path.startsWith("electric_")
            && !path.contains("button") && state.hasProperty(BlockStateProperties.POWERED);
    }

    /** True when the switch's lever is on (lights asked for). */
    public static boolean isOn(BlockState state) {
        if (isRefurbished(state)) {
            return state.getValue(BlockStateProperties.ENABLED);
        }
        if (isPgLv(state)) {
            return !state.getValue(BlockStateProperties.OPEN);
        }
        if (isCeeCutOff(state)) {
            BooleanProperty closed = closedProperty(state);
            return closed != null && state.getValue(closed);
        }
        return isIdenLight(state) && state.getValue(BlockStateProperties.POWERED);
    }

    /** True when the switch is reached by a working electricity network. */
    public static boolean isPowered(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (isRefurbished(state)) {
            return state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED);
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof ApplianceNode node && node.appliancePowered();
    }

    /**
     * Flips the switch the way an empty-handed right-click does, in vanilla's order: {@code useItemOn} with an
     * empty stack first (the CEE Cut Off Switch answers there), then {@code useWithoutItem} if the block passes
     * (Refurbished, Iden, Power Grid). The block's own click sound, state change and power update follow. A
     * NeoForge fake player is the user (empty hand, not sneaking, as PG's switch checks). The hit is the block
     * centre, clear of the PG switch's end terminals. Returns false if it is no longer a switch.
     */
    public static boolean use(ServerLevel level, BlockPos pos, @Nullable Entity user) {
        BlockState state = level.getBlockState(pos);
        if (!isSwitch(state)) {
            return false;
        }
        Direction face = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
            ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
            : state.hasProperty(BlockStateProperties.FACING) ? state.getValue(BlockStateProperties.FACING) : Direction.UP;
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        ItemInteractionResult withItem = state.useItemOn(ItemStack.EMPTY, level, player, InteractionHand.MAIN_HAND, hit);
        if (withItem == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
            state.useWithoutItem(level, player, hit);
        }
        return true;
    }

    // --- per-villager daily bookkeeping (entity persistent data) -------------------------------------------------

    private static CompoundTag data(Entity villager, Level level) {
        CompoundTag root = villager.getPersistentData();
        CompoundTag tag = root.getCompound(TAG);
        long today = day(level);
        if (tag.getLong(DAY) != today) {
            tag.putLong(DAY, today);
            tag.putLongArray(TRIED, new long[0]);
        }
        root.put(TAG, tag);
        return tag;
    }

    public static boolean triedToday(Entity villager, Level level, BlockPos pos) {
        long key = pos.asLong();
        for (long tried : data(villager, level).getLongArray(TRIED)) {
            if (tried == key) {
                return true;
            }
        }
        return false;
    }

    public static void markTried(Entity villager, Level level, BlockPos pos) {
        CompoundTag tag = data(villager, level);
        long[] old = tag.getLongArray(TRIED);
        long[] next = new long[old.length + 1];
        System.arraycopy(old, 0, next, 0, old.length);
        next[old.length] = pos.asLong();
        tag.putLongArray(TRIED, next);
    }

    /**
     * Forgets today's tried switches. Called after a villager switched the lights off on the way out: the next
     * time home is a new trip, so the same switches may be turned on again (a failed attempt still blocks retries
     * until then, so a broken circuit never loops).
     */
    public static void clearTried(Entity villager, Level level) {
        data(villager, level).putLongArray(TRIED, new long[0]);
    }

    public static boolean boostedToday(Entity villager, Level level) {
        CompoundTag tag = data(villager, level);
        return tag.contains(BOOST_DAY) && tag.getLong(BOOST_DAY) == day(level);
    }

    public static void markBoosted(Entity villager, Level level) {
        data(villager, level).putLong(BOOST_DAY, day(level));
    }
}
