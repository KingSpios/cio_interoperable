package com.cio.createinteroperable.radio.ccee;

import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.RadioHissPacket;
import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.reception.RadioReception;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.mixin.ccee.CEERadioStationAccessor;
import com.newclear.ccceaddon.block.entity.CEERadioStation;
import com.newclear.ccceaddon.block.entity.CEESpeakerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Open-receiver hiss for the ComputerCraft CEE Addon's stand-alone radio: a Radio Modem half
 * that plays radio audio on its Signal pin's Electric Speakers by itself (live, RX antennas,
 * speakers, no computer, no TX antenna: the addon's {@code isAutoSpeaker}) is silent between
 * transmissions, where a real receiver with its squelch open hisses. Every
 * {@value #CHECK_EVERY_TICKS} ticks such a half with no audio sounding for
 * {@value #AFTER_AUDIO_TICKS} ticks, and nothing CIO plays there heard lately, notes its
 * powered speakers here ({@code CEERadioStationHissMixin}), and players within
 * {@value #RANGE} blocks are sent the hissing ones; the hiss stops while audio plays. The same
 * check hands the half's speakers to {@link ModemSpeakers}, so they also play
 * stations' music and sounds and Radio Telephone calls (the addon itself plays only typed
 * audio). Addon calls are fenced: if its shape changes the speakers just stay quiet.
 */
public final class RadioHiss {
    private static final int CHECK_EVERY_TICKS = 10;
    /** The hiss comes back this long after the last audio (a pause between words isn't the end of a broadcast). */
    private static final int AFTER_AUDIO_TICKS = 30;
    /** A speaker not noted for this long has stopped hissing. */
    private static final int HOLD_TICKS = 2 * CHECK_EVERY_TICKS;
    private static final double RANGE = 24.0;

    /** Per dimension: hissing speaker &rarr; game time last noted. Server thread only. */
    private static final Map<ResourceKey<Level>, Map<Long, Long>> HISSING = new HashMap<>();
    /** Players last sent a non-empty list, so they hear when it empties. */
    private static final Set<UUID> HEARING = new HashSet<>();

    private static boolean broken;

    private RadioHiss() {
    }

    /**
     * From the modem half's server tick. Returns the game time audio last sounded on its
     * speakers (kept on the half by the mixin), given the previous one.
     */
    public static long stationTick(ServerLevel level, CEERadioStation station, long lastAudio) {
        if (broken) {
            return lastAudio;
        }
        try {
            long now = level.getGameTime();
            if (station.audioSink().isPlaying()) {
                lastAudio = now;
            }
            if (Math.floorMod(now + station.getBlockPos().asLong() + station.half(), CHECK_EVERY_TICKS) != 0
                    || !station.isLive() || !station.isAutoSpeaker()) {
                return lastAudio;
            }
            List<BlockPos> speakers = ((CEERadioStationAccessor) station).cio$speakers();
            if (speakers == null) {
                return lastAudio;
            }
            List<BlockPos> powered = new ArrayList<>();
            for (BlockPos pos : speakers) {
                if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CEESpeakerBlockEntity speaker
                        && speaker.isGatePowered()) {
                    powered.add(pos.immutable());
                }
            }
            // The speakers also play what CIO's radio receivers do (stations' music and sounds, phone calls).
            ModemSpeakers.INSTANCE.feed(level, station.getBlockPos(), station.half(), station.getChannel(),
                    new Antennas(station.rxWorld(level), station.rxAxes(level)), powered);
            if (now - lastAudio < AFTER_AUDIO_TICKS) {
                return lastAudio;
            }
            RadioReception reception = RadioReception.of(level.getServer());
            Map<Long, Long> hissing = HISSING.computeIfAbsent(level.dimension(), k -> new HashMap<>());
            for (BlockPos pos : powered) {
                if (!reception.hearing(RadioPlace.of(level, pos))) {
                    hissing.put(pos.asLong(), now);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            broken = true;
            HISSING.clear();
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: Electric Speakers on a radio modem "
                    + "no longer hiss between transmissions", e);
        }
        return lastAudio;
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_EVERY_TICKS != 0 || HISSING.isEmpty() && HEARING.isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.serverLevel();
            long cutoff = level.getGameTime() - HOLD_TICKS;
            List<BlockPos> near = new ArrayList<>();
            for (Map.Entry<Long, Long> entry : HISSING.getOrDefault(level.dimension(), Map.of()).entrySet()) {
                BlockPos pos = BlockPos.of(entry.getKey());
                if (entry.getValue() >= cutoff && pos.closerToCenterThan(player.position(), RANGE)) {
                    near.add(pos);
                }
            }
            if (near.isEmpty() && !HEARING.remove(player.getUUID())) {
                continue;
            }
            if (near.size() > RadioHissPacket.MAX) {
                near.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player.position())));
                near = near.subList(0, RadioHissPacket.MAX);
            }
            if (!near.isEmpty()) {
                HEARING.add(player.getUUID());
            }
            PacketDistributor.sendToPlayer(player, new RadioHissPacket(List.copyOf(near)));
        }
        for (Map.Entry<ResourceKey<Level>, Map<Long, Long>> entry : HISSING.entrySet()) {
            ServerLevel level = server.getLevel(entry.getKey());
            long cutoff = level == null ? Long.MAX_VALUE : level.getGameTime() - HOLD_TICKS;
            entry.getValue().values().removeIf(at -> at < cutoff);
        }
        HISSING.values().removeIf(Map::isEmpty);
    }

    /** A receiver (or its wired speaker) wants to hiss: note it now. Safe to call from any receiver source. */
    public static void noteHiss(ServerLevel level, BlockPos pos) {
        if (broken) {
            return;
        }
        Map<Long, Long> hissing = HISSING.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        hissing.put(pos.immutable().asLong(), level.getGameTime());
    }

    /** A receiver (or its wired speaker) no longer wants to hiss (now hearing, turned off, etc). */
    public static void stopHiss(ServerLevel level, BlockPos pos) {
        Map<Long, Long> hissing = HISSING.get(level.dimension());
        if (hissing != null) {
            hissing.remove(pos.asLong());
            if (hissing.isEmpty()) {
                HISSING.remove(level.dimension());
            }
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        HISSING.clear();
        HEARING.clear();
    }
}
