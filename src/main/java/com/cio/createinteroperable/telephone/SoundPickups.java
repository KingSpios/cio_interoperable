package com.cio.createinteroperable.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Places that hear the world the way a phone on an answered call does, for a computer
 * instead of a far phone: the Microphone ({@code microphone.ccee}); and a phone whose call goes
 * on the radio, for the sounds it sends on the air ({@code telephone.ccee.CallOnAir}, sounds only). Voice reaches them
 * through the voice relay ({@code voice.VoiceCallTracker}, into {@code voice.CallAudio#MIC}
 * under the place's key); every other sound through {@link TelephoneSoundRelay}, which
 * hands each one to {@link Pickup#hear} as a {@link Heard} instead of playing it anywhere.
 *
 * <p>Live pickups are published by the block itself: on the server, while a computer
 * listens ({@link #setLive}); on each client, so it reports the client-only sounds near
 * it ({@link #setClientLive}, read by {@link TelephoneSoundClient}). Server thread and
 * client thread each keep their own set. Neutral: no optional mod.</p>
 */
public final class SoundPickups {

    /** A one-off sound. */
    public static final int PLAY = 0;
    /** A loop (a machine's hum) or a song (a jukebox) started; {@link Heard#id} names it until {@link #STOP}. */
    public static final int START = 1;
    /** A loop's volume or pitch changed. */
    public static final int UPDATE = 2;
    /** A loop or song ended. */
    public static final int STOP = 3;

    /**
     * Something a pickup heard: {@code op} one of {@link #PLAY} / {@link #START} /
     * {@link #UPDATE} / {@link #STOP}; {@code id} the loop or song (0 for a one-off);
     * {@code volume} how loud it is at the pickup (0-1); {@code elapsed} how many ticks into
     * it a loop or song already is when it starts (-1 when unknown); {@code song} for a
     * jukebox song.
     */
    public record Heard(int op, int id, ResourceLocation sound, SoundSource source, float volume, float pitch,
                        int elapsed, boolean song) {
    }

    /** A live pickup: told what it hears, on the server thread. */
    public interface Pickup {
        void hear(Heard heard);

        /**
         * Whether voices around it are captured too ({@code voice.CallAudio#MIC} under its place).
         * False for a pickup on a phone, whose voice the phone's own call already captures.
         */
        default boolean capturesVoice() {
            return true;
        }

        /**
         * Whether it also hears what radios and speakers near it play (a call's sounds on the
         * air): true for a phone's own broadcast; false for a Microphone, whose computer may
         * well be feeding the very radio beside it.
         */
        default boolean hearsPlayback() {
            return false;
        }
    }

    /** Where a live pickup is. */
    public record Place(ResourceKey<Level> dimension, BlockPos pos) {
    }

    /** Server thread only. */
    private static final Map<Place, Pickup> SERVER = new LinkedHashMap<>();
    /** {@link #SERVER}'s places, rebuilt when one comes or goes (every sound event reads it). */
    private static List<Place> places = List.of();
    /** Client thread only: block entities, so a level change or a removed block drops out by itself. */
    private static final Set<BlockEntity> CLIENT = Collections.newSetFromMap(new WeakHashMap<>());

    private SoundPickups() {
    }

    /** {@code pickup} hears from {@code pos} from now on; null when it no longer does. Server thread. */
    public static void setLive(ServerLevel level, BlockPos pos, @Nullable Pickup pickup) {
        Place place = new Place(level.dimension(), pos.immutable());
        boolean changed = pickup == null ? SERVER.remove(place) != null : SERVER.put(place, pickup) == null;
        if (changed) {
            places = List.copyOf(SERVER.keySet());
        }
    }

    /** The live pickup at {@code pos}, or null. Server thread. */
    @Nullable
    static Pickup at(ResourceKey<Level> dimension, BlockPos pos) {
        return SERVER.get(new Place(dimension, pos));
    }

    /** Whether the live pickup at {@code place} captures voices too ({@link Pickup#capturesVoice}). Server thread. */
    public static boolean capturesVoice(Place place) {
        Pickup pickup = SERVER.get(place);
        return pickup != null && pickup.capturesVoice();
    }

    /** Whether the live pickup at {@code place} hears radio playback too ({@link Pickup#hearsPlayback}). Server thread. */
    static boolean hearsPlayback(Place place) {
        Pickup pickup = SERVER.get(place);
        return pickup != null && pickup.hearsPlayback();
    }

    /** Every live pickup's place. Server thread. */
    public static List<Place> places() {
        return places;
    }

    static void clearServer() {
        SERVER.clear();
        places = List.of();
    }

    /** Whether this client should report the client-only sounds near {@code be}. Client thread. */
    public static void setClientLive(BlockEntity be, boolean live) {
        if (live) {
            CLIENT.add(be);
        } else {
            CLIENT.remove(be);
        }
    }

    /** Live pickups this client sees in {@code level}. Client thread. */
    public static List<BlockPos> clientLive(Level level) {
        if (CLIENT.isEmpty()) {
            return List.of();
        }
        List<BlockPos> out = new ArrayList<>();
        for (BlockEntity be : CLIENT) {
            if (be.getLevel() == level && !be.isRemoved()) {
                out.add(be.getBlockPos().immutable());
            }
        }
        return out;
    }
}
