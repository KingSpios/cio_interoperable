package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether each Fairy Lights hanging-lights string has power, and so may light.
 *
 * <p>With {@link CIOConfig#FAIRY_LIGHTS_ENFORCE_POWER} on (off by default) a string lights only while
 * Fairy Lights' own switch is on <b>and</b> this says it is powered; a string nothing feeds stays dark,
 * and right-clicking it only flips the switch. The server decides ({@link #setPowered}) and tells the
 * clients ({@link FairyLightsPowerPacket}), which draw the lamps from what they were told.</p>
 *
 * <p>Phase 1 (0.1.430) has no source yet: nothing calls {@link #setPowered}, so every string is
 * dark while the option is on. The Power Grid and Electro Energetics feeds come next.</p>
 */
public final class FairyLightsPower {
    /** Items that cut any Fairy Lights string (right-click it): Electro Energetics' and Power Grid's wire cutters. */
    public static final TagKey<Item> CUTTERS = TagKey.create(Registries.ITEM, CreateInteroperable.rl("fairy_light_cutters"));
    /** Lamps that burn a real flame (Fairy Lights' candle and oil lanterns): they need no power and draw none. */
    public static final TagKey<Item> FLAMES = TagKey.create(Registries.ITEM, CreateInteroperable.rl("fairy_lights_flames"));
    /** Holding one of these (a wire spool, a cord) shows a string end's wiring readout, as goggles do. */
    public static final TagKey<Item> WIRING_TOOLS = TagKey.create(Registries.ITEM, CreateInteroperable.rl("fairy_lights_wiring_tools"));

    /** Server: per level, the strings that have power. */
    private static final Map<Level, Map<UUID, Boolean>> SERVER = Collections.synchronizedMap(new WeakHashMap<>());
    /** Client: what the server said, for the level the player is in. */
    private static final Map<UUID, Boolean> CLIENT = new ConcurrentHashMap<>();

    private FairyLightsPower() {
    }

    /** "Enforce Fairy Lights hanging lights power need": off by default; every bit of the grid support hangs on it. */
    public static boolean requirePower() {
        return CIOConfig.SPEC.isLoaded() && CIOConfig.FAIRY_LIGHTS_ENFORCE_POWER.get();
    }

    /** Whether the string {@code id} may light: always without the option, else only while powered. */
    public static boolean mayLight(Level level, UUID id) {
        if (!requirePower()) {
            return true;
        }
        Boolean powered = level.isClientSide ? CLIENT.get(id) : strings(level).get(id);
        return powered != null && powered;
    }

    private static Map<UUID, Boolean> strings(Level level) {
        return SERVER.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
    }

    /** A feed reports whether string {@code id} has power; the players in that level hear of changes. */
    public static void setPowered(ServerLevel level, UUID id, boolean powered) {
        Boolean was = strings(level).put(id, powered);
        if (was == null ? powered : was != powered) {
            PacketDistributor.sendToPlayersInDimension(level, new FairyLightsPowerPacket(List.of(new FairyLightsPowerPacket.Entry(id, powered))));
        }
    }

    /** The string {@code id} is gone (removed, cut, broken). */
    public static void forget(Level level, UUID id) {
        if (level instanceof ServerLevel server) {
            if (strings(server).remove(id) != null) {
                PacketDistributor.sendToPlayersInDimension(server, new FairyLightsPowerPacket(List.of(new FairyLightsPowerPacket.Entry(id, false))));
            }
        } else {
            CLIENT.remove(id);
        }
    }

    /** Everything the server knows for {@code player}'s level, sent when they join it. */
    public static void sendAll(ServerPlayer player) {
        List<FairyLightsPowerPacket.Entry> entries = new ArrayList<>();
        boolean first = true; // only the first batch clears what the client knew
        for (Map.Entry<UUID, Boolean> e : strings(player.serverLevel()).entrySet()) {
            if (entries.size() >= FairyLightsPowerPacket.MAX) {
                PacketDistributor.sendToPlayer(player, new FairyLightsPowerPacket(entries, first));
                entries = new ArrayList<>();
                first = false;
            }
            entries.add(new FairyLightsPowerPacket.Entry(e.getKey(), e.getValue()));
        }
        PacketDistributor.sendToPlayer(player, new FairyLightsPowerPacket(entries, first));
    }

    static void accept(List<FairyLightsPowerPacket.Entry> entries, boolean full) {
        if (full) {
            CLIENT.clear();
        }
        for (FairyLightsPowerPacket.Entry entry : entries) {
            if (entry.powered()) {
                CLIENT.put(entry.id(), true);
            } else {
                CLIENT.remove(entry.id());
            }
        }
    }
}
