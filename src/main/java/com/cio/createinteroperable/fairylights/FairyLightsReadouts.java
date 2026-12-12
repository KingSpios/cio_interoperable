package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * What each fed Fairy Lights string looks like electrically, for the look-at readout at its ends
 * ({@code fairylights.client.FairyLightsReadoutClient}): which grid, how it is wired, what each
 * electric lamp gets against its rating, and how many lamps / flame lanterns it has. The grid sides
 * publish ({@link #put}); every {@link #SYNC_EVERY} ticks the players in the level get the lot
 * ({@link FairyLightsReadoutPacket}). Nothing here needs a grid mod.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class FairyLightsReadouts {
    public enum Grid { CEE, PG }

    public enum Wiring { NONE, PARALLEL, SERIES }

    public record Readout(BlockPos end1, BlockPos end2, Grid grid, Wiring wiring, float volts, float rated, int lamps, int flames) {
    }

    private record Entry(Readout readout, long at) {
    }

    private static final int SYNC_EVERY = 10;
    private static final long STALE = 40;
    private static final Map<Level, Map<UUID, Entry>> SERVER = Collections.synchronizedMap(new WeakHashMap<>());

    private FairyLightsReadouts() {
    }

    /** A grid side's view of string {@code id} this tick. */
    public static void put(ServerLevel level, UUID id, Readout readout) {
        SERVER.computeIfAbsent(level, l -> new HashMap<>()).put(id, new Entry(readout, level.getGameTime()));
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % SYNC_EVERY != 0 || !FairyLightsPower.requirePower()) {
            return;
        }
        Map<UUID, Entry> entries = SERVER.get(level);
        if (entries == null) {
            return;
        }
        long now = level.getGameTime();
        entries.values().removeIf(e -> now - e.at() > STALE);
        List<Readout> readouts = new ArrayList<>();
        for (Entry e : entries.values()) {
            if (readouts.size() < FairyLightsReadoutPacket.MAX) {
                readouts.add(e.readout());
            }
        }
        if (!readouts.isEmpty() || !level.players().isEmpty()) {
            PacketDistributor.sendToPlayersInDimension(level, new FairyLightsReadoutPacket(readouts));
        }
    }

    // --- Client ----------------------------------------------------------

    private static volatile Map<BlockPos, List<Readout>> client = Map.of();

    static void accept(List<Readout> readouts) {
        Map<BlockPos, List<Readout>> byEnd = new HashMap<>();
        for (Readout r : readouts) {
            byEnd.computeIfAbsent(r.end1(), p -> new ArrayList<>()).add(r);
            byEnd.computeIfAbsent(r.end2(), p -> new ArrayList<>()).add(r);
        }
        client = byEnd;
    }

    /** Client: the fed strings with an end at this block. */
    public static List<Readout> at(BlockPos pos) {
        return client.getOrDefault(pos, List.of());
    }
}
