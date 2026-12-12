package com.cio.createinteroperable.appliance;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.letsdo.LetsDoAppliances;
import com.cio.createinteroperable.urbandecor.UrbanCold;
import com.cio.createinteroperable.urbandecor.UrbanDecorAppliances;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The universal wrapper for CIO's appliance behaviours: a registry of
 * {@link ApplianceAdapter}s, one per addon, and the one tick that drives every
 * appliance they recognise. Block entities are found as they enter a chunk
 * ({@code LevelChunkAppliancesMixin} &rarr; {@link #track}), so no addon needs a
 * mixin of its own to be ticked; a second addon's fridge is one more adapter.
 *
 * <p>Once a second each running appliance gets {@link ApplianceTransforms#advance}; those with
 * something to work on are reported to nearby players, so only they hum ({@link ApplianceHumPacket}).
 * Tracked block entities sit in a weak set: an unloaded or removed one drops out
 * on its own.</p>
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class Appliances {
    /** Ticks between runs of the engine. */
    public static final int INTERVAL = 20;

    private static final List<ApplianceAdapter> ADAPTERS = new ArrayList<>(List.of(new UrbanDecorAppliances(), new LetsDoAppliances()));
    /** Server-side and client-side block entities are different objects on different threads, so they sit in different sets. */
    private static final Set<BlockEntity> TRACKED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<BlockEntity> TRACKED_CLIENT = Collections.newSetFromMap(new WeakHashMap<>());
    /** Reports reach players this close (a little past the hum's 7 blocks, so it can fade in). */
    private static final double REPORT_RANGE = 10.0;
    /** Players last sent a non-empty list, who get one empty list when it ends. */
    private static final Set<UUID> HEARING = new java.util.HashSet<>();

    private Appliances() {
    }

    /** Adds an addon's adapter; called by that addon's module (Refurbished Furniture's), so this class never touches its types. */
    public static void register(ApplianceAdapter adapter) {
        ADAPTERS.add(adapter);
    }

    /** The adapter that recognises {@code be}, or null. */
    static ApplianceAdapter adapterFor(BlockEntity be) {
        for (ApplianceAdapter adapter : ADAPTERS) {
            if (adapter.kind(be) != null) {
                return adapter;
            }
        }
        return null;
    }

    /** Called as a block entity enters a chunk, on either side. */
    public static void track(BlockEntity be) {
        if (be.getLevel() == null) {
            return;
        }
        if (adapterFor(be) != null) {
            (be.getLevel().isClientSide ? TRACKED_CLIENT : TRACKED).add(be);
            // Urban Decor's fridge and freezer have no ticker: their power node joins the grid here.
            if (be instanceof UrbanCold cold) {
                cold.cio$coldPowered();
            }
        }
    }

    /** The appliances of the client's level (client thread only), for what only the client does: sounds. */
    public static List<BlockEntity> clientSnapshot() {
        return new ArrayList<>(TRACKED_CLIENT);
    }

    /** The adapter's kind of {@code be} if it is running right now, else null. */
    public static ApplianceKind runningKind(BlockEntity be) {
        ApplianceAdapter adapter = adapterFor(be);
        return adapter != null && adapter.running(be) ? adapter.kind(be) : null;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % INTERVAL != 0) {
            return;
        }
        List<BlockPos> working = new ArrayList<>();
        for (BlockEntity be : new ArrayList<>(TRACKED)) {
            if (be.isRemoved() || be.getLevel() != level || !level.isLoaded(be.getBlockPos())) {
                continue;
            }
            ApplianceAdapter adapter = adapterFor(be);
            if (adapter != null && adapter.running(be)
                    && ApplianceTransforms.advance(level, be, adapter.kind(be), adapter.items(be), INTERVAL)) {
                working.add(be.getBlockPos().immutable());
            }
        }
        report(level, working);
    }

    /** Sends each player in this level the working appliances near them; an empty list once when none are left. */
    private static void report(ServerLevel level, List<BlockPos> working) {
        for (ServerPlayer player : level.players()) {
            List<BlockPos> near = new ArrayList<>();
            for (BlockPos pos : working) {
                if (pos.distToCenterSqr(player.position()) <= REPORT_RANGE * REPORT_RANGE) {
                    near.add(pos);
                }
            }
            if (!near.isEmpty()) {
                HEARING.add(player.getUUID());
                PacketDistributor.sendToPlayer(player, new ApplianceHumPacket(near.subList(0, Math.min(64, near.size()))));
            } else if (HEARING.remove(player.getUUID())) {
                PacketDistributor.sendToPlayer(player, new ApplianceHumPacket(List.of()));
            }
        }
    }
}
