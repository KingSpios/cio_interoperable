package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.CIOConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * World sounds down the line: what a phone on an answered call hears is played out of the
 * phone at the other end (both ways, every phone kind, no other mod needed), through the
 * line's loss of quality ({@link PhoneLineFilter}, applied by the listening clients).
 *
 * <p>Three sources, because Minecraft makes sounds in three ways:</p>
 * <ul>
 *     <li><b>Server sounds</b> (note blocks, doors, mobs, footsteps, explosions, anything
 *     played through {@code Level.playSound} on the server): {@link PlayLevelSoundEvent},
 *     replayed once at the far phone.</li>
 *     <li><b>Client-only sounds</b> (mods play many machine sounds on the client alone:
 *     Power Grid's alarm bell and generators, Create's engines): the clients that see the
 *     phone on a call report them ({@link TelephoneSoundReportPacket}); one-offs are
 *     replayed once, loops are kept going at the far phone while some client keeps
 *     reporting them, and follow their volume and pitch.</li>
 *     <li><b>Songs</b>: jukeboxes and the other music blocks that use Minecraft's jukebox
 *     song event (Let's Do Furniture's gramophone, Beachparty's radio), which each client
 *     starts itself ({@link SongTracker}): the song starts at the far phone where the
 *     player is in it, so a call connected mid-song joins it mid-song, and stops with it.</li>
 * </ul>
 *
 * <p>Besides the far phone, anything else listening to a phone ({@link TelephoneListeners}:
 * a radio receiver tuned to a Radio Telephone's channel) gets the same sounds, at its own
 * volume.</p>
 *
 * <p>A client loop keeps time too: the first client to report it says how far into it it
 * is, and the far phone starts it there (Refurbished Furniture's television carries on with
 * the same programme rather than starting it over).</p>
 *
 * <p>A phone hears a sound within {@link #PICKUP_RANGE} blocks, as loud as the sound
 * would be at the phone (Minecraft's own linear fall-off over the sound's range). The far
 * phone's speaker carries it 8 blocks ({@link PhoneLineSound}, client side). A sound the server played and
 * a client also played itself (a player's own footsteps, block placing) is relayed once.</p>
 *
 * <p>Radio stations (a computer broadcasting what a Microphone hears) put their sounds on the
 * air as lists; every radio receiver tuned to one plays them ({@link #cast}, {@link #castOnce}):
 * songs and loops are kept going while the station is heard, and a receiver tuned in part-way
 * joins them part-way.</p>
 *
 * <p>What a radio or speaker plays (a station's sounds, a call it listens to) is a sound like
 * any other to the phones near it ({@link #overhear}): a phone on a call within
 * {@link #OVERHEAR_RANGE} blocks of a radio sends what the radio plays down its own line too,
 * as loud as it is at the phone. Never a phone's own call coming back to it (the sounds around
 * the phone itself, or its partner's), and only once: what a phone overheard isn't overheard
 * again further on.</p>
 *
 * <p>Microphones ({@link SoundPickups}) hear the same three sources by the same rules, but
 * nothing is played for them: each sound is handed to the microphone as a
 * {@link SoundPickups.Heard} (one-offs, and a start / change / end for each loop and song),
 * for the computer it is cabled to.</p>
 */
public final class TelephoneSoundRelay {
    private static final int SCAN_EVERY_TICKS = 5;
    /** Farthest a phone picks a sound up from. */
    public static final double PICKUP_RANGE = 16.0;
    /** The far phone is a small speaker: quieter than being there. */
    private static final float SPEAKER_GAIN = 0.8f;
    /** Below this a relayed sound isn't worth sending. */
    private static final float MIN_GAIN = 0.02f;
    /** A jukebox song's range: it plays at volume 4. */
    private static final double SONG_RANGE = 64.0;
    /** How far a radio's speaker carries to a phone (as far as players hear it). */
    static final double OVERHEAR_RANGE = 8.0;
    /** A client loop not reported for this long has stopped. */
    private static final int LOOP_TIMEOUT_TICKS = 25;
    /** Same sound, same place, from a different origin, within this many ticks: one sound. */
    private static final int DEDUPE_TICKS = 10;
    /** One-off sounds a far phone plays at most, per second (bursts allowed up to this). */
    private static final double ONCE_BUDGET = 40.0;
    /** Reports a player may send per second (bursts allowed up to this). */
    private static final double REPORT_BUDGET = 60.0;

    /**
     * A phone on an answered call ({@code near}) and where its sounds come out ({@code far}):
     * the phone at the other end, or another listener, at {@code gain}; {@code speaker} when
     * {@code far} is a listener (a radio), whose playback the phones near it overhear.
     */
    private record Line(ResourceKey<Level> dimension, BlockPos near, BlockPos far, float gain, float quality,
                        boolean speaker) {
    }

    /** A sound kept going at a far phone: a jukebox song, or a client-reported loop. */
    private static final class Kept {
        final ResourceKey<Level> dimension;
        final BlockPos far;
        final int key;
        ResourceLocation sound;
        SoundSource source;
        float volume, pitch, sentVolume, sentPitch;
        boolean looping;
        /** The quality it is heard at there ({@link PhoneLineFilter#FULL}, or poor: a radio a channel off). */
        float quality = PhoneLineFilter.FULL;
        /** A song ({@link SongTracker}), else a client-reported loop. */
        boolean song;
        /** A radio station's sound ({@link #cast}): kept until {@link #castUntil}, from station {@link #station}. */
        boolean cast;
        int station;
        long castUntil;
        /** The server tick its playback started on, for joining it part-way; {@link #NO_SYNC} when unknown. */
        long syncStart = NO_SYNC;
        /** Played by a radio or speaker, so the phones near {@link #far} overhear it. */
        boolean speaker;
        /** A copy of a radio's sound a phone near it overheard ({@link #overhear}); never overheard again. */
        boolean overheard;
        /** The phone whose call it carries (whose surroundings it is), or null: never overheard back into that call. */
        @Nullable
        BlockPos origin;
        /** Loops: who reports it, and the tick they last did; whose playback position it keeps to. */
        final Map<UUID, Long> reporters = new HashMap<>();
        @Nullable
        UUID timekeeper;
        /** Players it was started for. */
        final Set<UUID> sentTo = new HashSet<>();
        boolean wanted;

        Kept(ResourceKey<Level> dimension, BlockPos far, int key) {
            this.dimension = dimension;
            this.far = far;
            this.key = key;
        }
    }

    private static final long NO_SYNC = Long.MIN_VALUE;
    /** A {@link CastSound} whose start isn't known. */
    public static final long UNKNOWN_START = NO_SYNC;
    /** A station's sounds keep playing at a receiver this long after it last heard the station. */
    private static final int CAST_TTL_TICKS = 240;
    /** A timekeeper's report this far off the loop's known start means it started over. */
    private static final int RESYNC_TICKS = 20;

    private record KeptKey(ResourceKey<Level> dimension, BlockPos far, int key) {
    }

    /** A sound relayed lately, for {@link #duplicate}. {@code origin} null = the server. */
    private record Recent(ResourceLocation sound, Vec3 at, long tick, @Nullable UUID origin) {
    }

    private static final class Bucket {
        double tokens;
        long tick;

        Bucket(double tokens, long tick) {
            this.tokens = tokens;
            this.tick = tick;
        }

        boolean take(long now, double perSecond) {
            tokens = Math.min(perSecond, tokens + (now - tick) * perSecond / 20.0);
            tick = now;
            if (tokens < 1.0) {
                return false;
            }
            tokens -= 1.0;
            return true;
        }
    }

    /** A loop or song a microphone hears, so it can be told when it changes or ends. */
    private static final class Picked {
        final ResourceLocation sound;
        final SoundSource source;
        final boolean song;
        /** A radio's sound the pickup overheard ({@link #overhear}). */
        boolean overheard;
        float volume, pitch, sentVolume, sentPitch;
        long songStart;
        /** Loops: who reports it, and the tick they last did. */
        final Map<UUID, Long> reporters = new HashMap<>();
        boolean wanted;

        Picked(ResourceLocation sound, SoundSource source, boolean song) {
            this.sound = sound;
            this.source = source;
            this.song = song;
        }
    }

    private record PickedKey(SoundPickups.Place place, int id) {
    }

    private static List<Line> lines = List.of();
    private static final Map<KeptKey, Kept> KEPT = new HashMap<>();
    private static final Map<PickedKey, Picked> PICKED = new HashMap<>();
    private static final Map<BlockPos, Deque<Recent>> RECENT = new HashMap<>();
    private static final Map<BlockPos, Bucket> ONCE_BUCKETS = new HashMap<>();
    private static final Map<UUID, Bucket> REPORT_BUCKETS = new HashMap<>();

    private TelephoneSoundRelay() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % SCAN_EVERY_TICKS != 0) {
            return;
        }
        long now = server.getTickCount();
        lines = CIOConfig.MUSIC_RELAY.get() ? findLines() : List.of();
        KEPT.values().forEach(kept -> kept.wanted = false);
        for (Line line : lines) {
            ServerLevel level = server.getLevel(line.dimension());
            if (level != null) {
                keepSongs(level, line);
            }
        }
        for (Iterator<Kept> it = KEPT.values().iterator(); it.hasNext(); ) {
            Kept kept = it.next();
            if (kept.overheard) {
                continue; // follows its radio's sound: see overhear
            }
            ServerLevel level = server.getLevel(kept.dimension);
            if (kept.cast) {
                kept.wanted = now <= kept.castUntil && CIOConfig.MUSIC_RELAY.get();
            } else if (!kept.song) {
                kept.reporters.values().removeIf(tick -> now - tick > LOOP_TIMEOUT_TICKS);
                if (kept.timekeeper != null && !kept.reporters.containsKey(kept.timekeeper)) {
                    kept.timekeeper = null;
                }
                kept.wanted = !kept.reporters.isEmpty() && hasLineTo(kept.dimension, kept.far);
            }
            if (!kept.wanted || level == null) {
                if (level != null) {
                    sendToTrackers(level, kept.far, TelephoneSoundPacket.stop(kept.far, kept.key));
                }
                it.remove();
            } else {
                sync(level, kept, now);
            }
        }
        overhear(server, now);
        tickPickups(server, now);
        RECENT.values().removeIf(recent -> {
            recent.removeIf(r -> now - r.tick() > DEDUPE_TICKS);
            return recent.isEmpty();
        });
        if (now % 1200 == 0) {
            ONCE_BUCKETS.clear();
            REPORT_BUCKETS.clear();
        }
    }

    /**
     * Everything playing out at {@code far} stops now, and no more comes until the lines are
     * next rebuilt from their sources (a radio receiver that lost power, see
     * {@link TelephoneListeners#silence}).
     */
    static void stopAt(ServerLevel level, BlockPos far) {
        lines = lines.stream().filter(line -> line.dimension() != level.dimension() || !line.far().equals(far)).toList();
        for (Iterator<Kept> it = KEPT.values().iterator(); it.hasNext(); ) {
            Kept kept = it.next();
            if (kept.dimension == level.dimension() && kept.far.equals(far)) {
                sendToTrackers(level, kept.far, TelephoneSoundPacket.stop(kept.far, kept.key));
                it.remove();
            }
        }
    }

    // --- radio stations ------------------------------------------------------------

    /**
     * A loop or song a radio station has on the air: {@code id} is the station's own name for
     * it, {@code startTick} the server tick it started ({@link #UNKNOWN_START} when unknown),
     * {@code volume} how loud it is where the station hears it (0-1).
     */
    public record CastSound(int id, ResourceLocation sound, SoundSource source, float volume, float pitch, boolean song,
                            long startTick) {
    }

    /**
     * The receiver at {@code far} hears {@code station}, which has {@code playing} on the air:
     * each is started there (part-way when its start is known) or kept going, at the
     * receiver's {@code gain} and {@code quality}; the station's sounds that are no longer in
     * {@code playing} stop. Call it whenever the station is heard; without that its sounds stop
     * after {@link #CAST_TTL_TICKS}. {@code origin}: the phone whose call the station carries,
     * or null. Server thread.
     */
    public static void cast(ServerLevel level, BlockPos far, int station, @Nullable BlockPos origin,
                            Collection<CastSound> playing, float gain, float quality) {
        if (!CIOConfig.MUSIC_RELAY.get()) {
            return;
        }
        long now = level.getServer().getTickCount();
        Set<Integer> keys = new HashSet<>();
        for (CastSound sound : playing) {
            int key = Objects.hash("cast", station, sound.id());
            keys.add(key);
            Kept kept = KEPT.computeIfAbsent(new KeptKey(level.dimension(), far.immutable(), key),
                    k -> new Kept(k.dimension(), k.far(), k.key()));
            boolean fresh = kept.sound == null;
            if (!fresh && (!sound.sound().equals(kept.sound) || kept.syncStart != sound.startTick())) {
                kept.sentTo.clear(); // another sound under the same name: start it over
            }
            kept.cast = true;
            kept.speaker = true;
            kept.origin = origin;
            kept.station = station;
            kept.castUntil = now + CAST_TTL_TICKS;
            kept.sound = sound.sound();
            kept.source = sound.source();
            kept.song = false;
            kept.looping = !sound.song();
            kept.syncStart = sound.startTick();
            kept.quality = quality;
            kept.volume = Math.max(0f, Math.min(1f, sound.volume())) * SPEAKER_GAIN * gain;
            kept.pitch = Math.max(0.5f, Math.min(2f, sound.pitch()));
            kept.wanted = true;
            if (fresh) {
                sync(level, kept, now);
            }
        }
        for (Iterator<Kept> it = KEPT.values().iterator(); it.hasNext(); ) {
            Kept kept = it.next();
            if (kept.cast && kept.station == station && kept.dimension == level.dimension() && kept.far.equals(far)
                    && !keys.contains(kept.key)) {
                sendToTrackers(level, kept.far, TelephoneSoundPacket.stop(kept.far, kept.key));
                it.remove();
            }
        }
    }

    /**
     * A one-off sound {@code station} put on the air, out of the receiver at {@code far}
     * ({@code origin} as for {@link #cast}). Server thread.
     */
    public static void castOnce(ServerLevel level, BlockPos far, int station, @Nullable BlockPos origin,
                                ResourceLocation sound, SoundSource source, float volume, float pitch, float gain,
                                float quality) {
        if (CIOConfig.MUSIC_RELAY.get()) {
            float played = Math.max(0f, Math.min(1f, volume)) * SPEAKER_GAIN * gain;
            float clamped = Math.max(0.5f, Math.min(2f, pitch));
            if (once(level, far, sound, source, played, clamped, far.getCenter(), new UUID(0L, station), quality)) {
                overhearOnce(level, far, origin, sound, source, played, clamped, quality);
            }
        }
    }

    /** Every station's sounds at {@code far} stop now (it was tuned elsewhere); its other lines carry on. */
    public static void stopCasts(ServerLevel level, BlockPos far) {
        for (Iterator<Kept> it = KEPT.values().iterator(); it.hasNext(); ) {
            Kept kept = it.next();
            if (kept.cast && kept.dimension == level.dimension() && kept.far.equals(far)) {
                sendToTrackers(level, kept.far, TelephoneSoundPacket.stop(kept.far, kept.key));
                it.remove();
            }
        }
    }

    /** Every phone on an answered call whose far phone agrees, as a {@link Line}. */
    private static List<Line> findLines() {
        List<Line> out = new ArrayList<>();
        for (TelephoneNode phone : TelephoneRegistry.serverPhones()) {
            if (phone instanceof BlockEntity be && be.getLevel() instanceof ServerLevel level) {
                BlockPos far = listener(level, phone);
                if (far != null) {
                    out.add(new Line(level.dimension(), phone.telephonePos().immutable(), far.immutable(), 1f,
                            PhoneLineFilter.FULL, false));
                }
            }
        }
        for (TelephoneListeners.Listener listener : TelephoneListeners.listeners()) {
            out.add(new Line(listener.dimension(), listener.from(), listener.to(), listener.gain(), listener.quality(),
                    true));
        }
        return out;
    }

    private static boolean hasLineTo(ResourceKey<Level> dimension, BlockPos far) {
        for (Line line : lines) {
            if (line.dimension() == dimension && line.far().equals(far)) {
                return true;
            }
        }
        return false;
    }

    /** Songs playing within {@link #PICKUP_RANGE} of {@code line}'s near phone ({@link SongTracker}): at its far phone. */
    private static void keepSongs(ServerLevel level, Line line) {
        for (SongTracker.Song song : SongTracker.near(level, line.near(), PICKUP_RANGE)) {
            double distance = Math.sqrt(song.pos().getCenter().distanceToSqr(line.near().getCenter()));
            float gain = (float) (1.0 - distance / SONG_RANGE) * SPEAKER_GAIN * line.gain();
            ResourceLocation sound = song.song().value().soundEvent().value().getLocation();
            int key = Objects.hash("song", song.pos());
            Kept kept = KEPT.computeIfAbsent(new KeptKey(line.dimension(), line.far(), key),
                    k -> new Kept(k.dimension(), k.far(), k.key()));
            if (!kept.song || !sound.equals(kept.sound) || kept.syncStart != song.startTick()) {
                // A new song, or the same one started again: (re)start it for everyone.
                kept.sentTo.clear();
            }
            kept.song = true;
            kept.speaker = line.speaker();
            kept.origin = line.near();
            kept.quality = line.quality();
            kept.sound = sound;
            kept.source = SoundSource.RECORDS;
            kept.syncStart = song.startTick();
            kept.looping = false;
            kept.volume = gain;
            kept.pitch = 1f;
            kept.wanted = true;
        }
    }

    /** Starts {@code kept} for the players newly near its far phone, and passes on a change in volume or pitch. */
    private static void sync(ServerLevel level, Kept kept, long now) {
        List<ServerPlayer> players = level.getChunkSource().chunkMap.getPlayers(new ChunkPos(kept.far), false);
        Set<UUID> present = new HashSet<>();
        boolean changed = Math.abs(kept.volume - kept.sentVolume) > 0.04f || Math.abs(kept.pitch - kept.sentPitch) > 0.02f;
        int offset = kept.syncStart == NO_SYNC ? 0 : (int) Math.max(0, now - kept.syncStart);
        for (ServerPlayer player : players) {
            present.add(player.getUUID());
            if (kept.sentTo.add(player.getUUID())) {
                PacketDistributor.sendToPlayer(player, new TelephoneSoundPacket(TelephoneSoundPacket.START, kept.far,
                        kept.key, kept.sound, kept.source, kept.volume, kept.pitch, level.random.nextLong(), offset,
                        kept.looping, TelephoneSoundPacket.filterFor(kept.quality, CIOConfig.LINE_COMPRESSION.get())));
            } else if (changed) {
                PacketDistributor.sendToPlayer(player, new TelephoneSoundPacket(TelephoneSoundPacket.UPDATE, kept.far,
                        kept.key, kept.sound, kept.source, kept.volume, kept.pitch, 0L, 0, kept.looping,
                        TelephoneSoundPacket.FILTER_NONE));
            }
        }
        // Players who wandered off get it started afresh (at the right point) if they come back.
        kept.sentTo.retainAll(present);
        kept.sentVolume = kept.volume;
        kept.sentPitch = kept.pitch;
    }

    /** A sound the server played: heard from the far phone of every line it is near enough to. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSoundAtPosition(PlayLevelSoundEvent.AtPosition event) {
        onServerSound(event, event.getPosition());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSoundAtEntity(PlayLevelSoundEvent.AtEntity event) {
        onServerSound(event, event.getEntity().position());
    }

    private static void onServerSound(PlayLevelSoundEvent event, Vec3 at) {
        List<SoundPickups.Place> pickups = SoundPickups.places();
        if ((lines.isEmpty() && pickups.isEmpty()) || !(event.getLevel() instanceof ServerLevel level)
                || event.getSound() == null) {
            return;
        }
        ResourceLocation sound = event.getSound().value().getLocation();
        double range = 16.0 * Math.max(1.0f, event.getNewVolume());
        for (Line line : lines) {
            if (line.dimension() != level.dimension()) {
                continue;
            }
            float gain = gainAt(line.near(), at, Math.min(1f, event.getNewVolume()), range) * SPEAKER_GAIN * line.gain();
            if (gain > 0f && once(level, line.far(), sound, event.getSource(), gain, event.getNewPitch(), at, null,
                    line.quality()) && line.speaker()) {
                overhearOnce(level, line.far(), line.near(), sound, event.getSource(), gain, event.getNewPitch(),
                        line.quality());
            }
        }
        if (!pickups.isEmpty() && CIOConfig.MUSIC_RELAY.get()) {
            for (SoundPickups.Place place : pickups) {
                if (place.dimension() == level.dimension()) {
                    float gain = gainAt(place.pos(), at, Math.min(1f, event.getNewVolume()), range);
                    pickedOnce(level, place, sound, event.getSource(), gain, event.getNewPitch(), at, null);
                }
            }
        }
    }

    /** A client's report of a sound only it played (see {@link TelephoneSoundReportPacket}). */
    static void onReport(ServerPlayer player, TelephoneSoundReportPacket report) {
        if (!(player.level() instanceof ServerLevel level) || !CIOConfig.MUSIC_RELAY.get()) {
            return;
        }
        long now = level.getServer().getTickCount();
        if (!REPORT_BUCKETS.computeIfAbsent(player.getUUID(), k -> new Bucket(REPORT_BUDGET, now)).take(now, REPORT_BUDGET)) {
            return;
        }
        // Only phones the player is near, sounds near the phone.
        if (player.position().distanceToSqr(report.phone().getCenter()) > 96 * 96
                || report.at().distanceToSqr(report.phone().getCenter()) > PICKUP_RANGE * PICKUP_RANGE) {
            return;
        }
        for (Line line : lines) {
            if (line.dimension() == level.dimension() && line.near().equals(report.phone())) {
                onReport(level, player, report, line, now);
            }
        }
        if (SoundPickups.at(level.dimension(), report.phone()) != null) {
            onPickupReport(level, player, report, new SoundPickups.Place(level.dimension(), report.phone().immutable()), now);
        }
    }

    /** {@code report} for one of the places its phone's sounds come out. */
    private static void onReport(ServerLevel level, ServerPlayer player, TelephoneSoundReportPacket report, Line line,
                                 long now) {
        float gain = Math.max(0f, Math.min(1f, report.gain())) * SPEAKER_GAIN * line.gain();
        float pitch = Math.max(0.5f, Math.min(2f, report.pitch()));
        switch (report.op()) {
            case TelephoneSoundReportPacket.ONCE -> {
                if (gain >= MIN_GAIN && once(level, line.far(), report.sound(), report.source(), gain, pitch, report.at(),
                        player.getUUID(), line.quality()) && line.speaker()) {
                    overhearOnce(level, line.far(), line.near(), report.sound(), report.source(), gain, pitch,
                            line.quality());
                }
            }
            case TelephoneSoundReportPacket.KEEP -> {
                int key = Objects.hash("loop", report.sound(), line.near());
                Kept kept = KEPT.computeIfAbsent(new KeptKey(line.dimension(), line.far(), key),
                        k -> new Kept(k.dimension(), k.far(), k.key()));
                boolean fresh = kept.sound == null;
                kept.sound = report.sound();
                kept.source = report.source();
                kept.looping = report.looping();
                kept.speaker = line.speaker();
                kept.origin = line.near();
                kept.quality = line.quality();
                kept.volume = gain;
                kept.pitch = pitch;
                kept.reporters.put(player.getUUID(), now);
                kept.wanted = true;
                if (report.elapsed() >= 0 && (kept.timekeeper == null || kept.timekeeper.equals(player.getUUID()))) {
                    long start = now - report.elapsed();
                    if (kept.syncStart != NO_SYNC && Math.abs(start - kept.syncStart) > RESYNC_TICKS) {
                        kept.sentTo.clear(); // it started over where the timekeeper is: so does the far phone
                    }
                    if (kept.syncStart == NO_SYNC || Math.abs(start - kept.syncStart) > RESYNC_TICKS) {
                        kept.syncStart = start;
                    }
                    kept.timekeeper = player.getUUID();
                }
                if (fresh) {
                    sync(level, kept, now);
                }
            }
            case TelephoneSoundReportPacket.STOP -> {
                int key = Objects.hash("loop", report.sound(), line.near());
                Kept kept = KEPT.get(new KeptKey(line.dimension(), line.far(), key));
                if (kept != null) {
                    kept.reporters.remove(player.getUUID());
                }
            }
            default -> {
            }
        }
    }

    /**
     * Plays {@code sound} once out of the phone at {@code far}, unless it is a duplicate or the
     * phone is saturated. True when it played.
     */
    private static boolean once(ServerLevel level, BlockPos far, ResourceLocation sound, SoundSource source, float gain,
                                float pitch, Vec3 at, @Nullable UUID origin, float quality) {
        if (gain < MIN_GAIN || duplicate(level, far, sound, at, origin)) {
            return false;
        }
        long now = level.getServer().getTickCount();
        if (!ONCE_BUCKETS.computeIfAbsent(far, k -> new Bucket(ONCE_BUDGET, now)).take(now, ONCE_BUDGET)) {
            return false;
        }
        sendToTrackers(level, far, new TelephoneSoundPacket(TelephoneSoundPacket.ONCE, far, 0, sound, source, gain, pitch,
                level.random.nextLong(), 0, false, TelephoneSoundPacket.filterFor(quality, CIOConfig.LINE_COMPRESSION.get())));
        return true;
    }

    // --- radios overheard ---------------------------------------------------------

    /**
     * The radios' and speakers' songs and loops, heard by the phones near them: each is kept
     * going at the far end of every line whose phone is within {@link #OVERHEAR_RANGE} (part-way
     * when its start is known), as loud as it is at the phone, until the radio stops it.
     */
    private static void overhear(MinecraftServer server, long now) {
        List<Kept> playing = new ArrayList<>();
        for (Kept kept : KEPT.values()) {
            if (kept.speaker && !kept.overheard) {
                playing.add(kept);
            }
        }
        for (Line line : lines) {
            for (Kept heard : playing) {
                if (heard.dimension != line.dimension() || !overhears(line.dimension(), line.near(), heard.far, heard.origin)) {
                    continue;
                }
                float gain = overheardGain(line.near(), heard.far) * heard.volume * SPEAKER_GAIN * line.gain();
                if (gain < MIN_GAIN) {
                    continue;
                }
                Kept kept = KEPT.computeIfAbsent(new KeptKey(line.dimension(), line.far(),
                        Objects.hash("overheard", heard.far, heard.key, line.near())), k -> new Kept(k.dimension(), k.far(), k.key()));
                if (kept.sound != null && (!heard.sound.equals(kept.sound) || kept.syncStart != heard.syncStart)) {
                    kept.sentTo.clear(); // the radio plays something else under that name now: start it over
                }
                kept.overheard = true;
                kept.origin = heard.origin;
                kept.sound = heard.sound;
                kept.source = heard.source;
                kept.looping = heard.looping;
                kept.syncStart = heard.syncStart;
                kept.quality = Math.min(heard.quality, line.quality());
                kept.volume = gain;
                kept.pitch = heard.pitch;
                kept.wanted = true;
            }
        }
        for (Iterator<Kept> it = KEPT.values().iterator(); it.hasNext(); ) {
            Kept kept = it.next();
            if (!kept.overheard) {
                continue;
            }
            ServerLevel level = server.getLevel(kept.dimension);
            if (!kept.wanted || level == null) {
                if (level != null) {
                    sendToTrackers(level, kept.far, TelephoneSoundPacket.stop(kept.far, kept.key));
                }
                it.remove();
            } else {
                sync(level, kept, now);
            }
        }
    }

    /** A one-off sound the radio at {@code speaker} just played at {@code volume}: out of every line near it, and to pickups. */
    private static void overhearOnce(ServerLevel level, BlockPos speaker, @Nullable BlockPos origin, ResourceLocation sound,
                                     SoundSource source, float volume, float pitch, float quality) {
        Vec3 at = speaker.getCenter();
        UUID from = new UUID(-1L, speaker.asLong());
        for (Line line : lines) {
            if (line.dimension() == level.dimension() && overhears(line.dimension(), line.near(), speaker, origin)) {
                float gain = overheardGain(line.near(), speaker) * volume * SPEAKER_GAIN * line.gain();
                once(level, line.far(), sound, source, gain, pitch, at, from, Math.min(quality, line.quality()));
            }
        }
        if (CIOConfig.MUSIC_RELAY.get()) {
            for (SoundPickups.Place place : SoundPickups.places()) {
                if (place.dimension() == level.dimension() && SoundPickups.hearsPlayback(place)
                        && overhears(place.dimension(), place.pos(), speaker, origin)) {
                    pickedOnce(level, place, sound, source, overheardGain(place.pos(), speaker) * volume, pitch, at, from);
                }
            }
        }
    }

    /**
     * Whether a phone (or pickup) at {@code near} overhears the radio at {@code speaker}: close
     * enough, not the radio itself, and not carrying {@code near}'s own call back to it (the
     * sounds around {@code near}, or around the phone it is on a call with).
     */
    private static boolean overhears(ResourceKey<Level> dimension, BlockPos near, BlockPos speaker, @Nullable BlockPos origin) {
        if (near.equals(speaker) || near.getCenter().distanceToSqr(speaker.getCenter()) > OVERHEAR_RANGE * OVERHEAR_RANGE) {
            return false;
        }
        if (origin == null) {
            return true;
        }
        if (origin.equals(near)) {
            return false;
        }
        for (Line line : lines) {
            if (line.dimension() == dimension && line.near().equals(near) && line.far().equals(origin)) {
                return false;
            }
        }
        return true;
    }

    /** How much of a radio's playback reaches {@code near}: falls off linearly to nothing at {@link #OVERHEAR_RANGE}. */
    private static float overheardGain(BlockPos near, BlockPos speaker) {
        double distance = Math.sqrt(near.getCenter().distanceToSqr(speaker.getCenter()));
        return (float) Math.max(0.0, 1.0 - distance / OVERHEAR_RANGE);
    }

    /**
     * True when the same sound, at the same spot, came through from another origin (the
     * server, or another player's client) within {@link #DEDUPE_TICKS}: the server's copy
     * of a sound a client also played itself, or two clients reporting one machine.
     * Otherwise remembers it.
     */
    private static boolean duplicate(ServerLevel level, BlockPos far, ResourceLocation sound, Vec3 at, @Nullable UUID origin) {
        long now = level.getServer().getTickCount();
        Deque<Recent> recent = RECENT.computeIfAbsent(far, k -> new ArrayDeque<>());
        for (Recent r : recent) {
            if (now - r.tick() <= DEDUPE_TICKS && r.sound().equals(sound) && !Objects.equals(r.origin(), origin)
                    && r.at().distanceToSqr(at) < 4.0) {
                return true;
            }
        }
        recent.addLast(new Recent(sound, at, now, origin));
        if (recent.size() > 64) {
            recent.removeFirst();
        }
        return false;
    }

    /** How loud a sound of {@code volume} and {@code range} at {@code at} is at {@code near} (a phone, a microphone); 0 if out of reach. */
    private static float gainAt(BlockPos near, Vec3 at, float volume, double range) {
        double distance = Math.sqrt(near.getCenter().distanceToSqr(at));
        if (distance > PICKUP_RANGE || distance >= range) {
            return 0f;
        }
        return (float) (volume * (1.0 - distance / range));
    }

    // --- microphones --------------------------------------------------------------

    /** A one-off sound {@code place}'s microphone heard, unless it is a duplicate or the microphone is saturated. */
    private static void pickedOnce(ServerLevel level, SoundPickups.Place place, ResourceLocation sound, SoundSource source,
                                   float gain, float pitch, Vec3 at, @Nullable UUID origin) {
        SoundPickups.Pickup pickup = SoundPickups.at(place.dimension(), place.pos());
        if (pickup == null || gain < MIN_GAIN || duplicate(level, place.pos(), sound, at, origin)) {
            return;
        }
        long now = level.getServer().getTickCount();
        if (ONCE_BUCKETS.computeIfAbsent(place.pos(), k -> new Bucket(ONCE_BUDGET, now)).take(now, ONCE_BUDGET)) {
            pickup.hear(new SoundPickups.Heard(SoundPickups.PLAY, 0, sound, source, gain, pitch, -1, false));
        }
    }

    /** A client's report of a sound only it played, near a microphone. */
    private static void onPickupReport(ServerLevel level, ServerPlayer player, TelephoneSoundReportPacket report,
                                       SoundPickups.Place place, long now) {
        float gain = Math.max(0f, Math.min(1f, report.gain()));
        float pitch = Math.max(0.5f, Math.min(2f, report.pitch()));
        switch (report.op()) {
            case TelephoneSoundReportPacket.ONCE ->
                    pickedOnce(level, place, report.sound(), report.source(), gain, pitch, report.at(), player.getUUID());
            case TelephoneSoundReportPacket.KEEP -> {
                int id = Objects.hash("loop", report.sound());
                PickedKey key = new PickedKey(place, id);
                Picked picked = PICKED.get(key);
                if (picked == null) {
                    picked = new Picked(report.sound(), report.source(), false);
                    PICKED.put(key, picked);
                    picked.sentVolume = gain;
                    picked.sentPitch = pitch;
                    SoundPickups.Pickup pickup = SoundPickups.at(place.dimension(), place.pos());
                    if (pickup != null) {
                        pickup.hear(new SoundPickups.Heard(SoundPickups.START, id, report.sound(), report.source(), gain,
                                pitch, report.elapsed(), false));
                    }
                }
                picked.volume = gain;
                picked.pitch = pitch;
                picked.reporters.put(player.getUUID(), now);
            }
            case TelephoneSoundReportPacket.STOP -> {
                Picked picked = PICKED.get(new PickedKey(place, Objects.hash("loop", report.sound())));
                if (picked != null) {
                    picked.reporters.remove(player.getUUID());
                }
            }
            default -> {
            }
        }
    }

    /**
     * Songs near each microphone (a start when one begins, an end when it is over), and the
     * loops clients report: their changes, and an end once nobody reports them or the
     * microphone stops listening.
     */
    private static void tickPickups(MinecraftServer server, long now) {
        boolean relay = CIOConfig.MUSIC_RELAY.get();
        PICKED.values().forEach(picked -> {
            if (picked.song || picked.overheard) {
                picked.wanted = false;
            }
        });
        for (SoundPickups.Place place : relay ? SoundPickups.places() : List.<SoundPickups.Place>of()) {
            ServerLevel level = server.getLevel(place.dimension());
            SoundPickups.Pickup pickup = SoundPickups.at(place.dimension(), place.pos());
            if (level == null || pickup == null) {
                continue;
            }
            for (SongTracker.Song song : SongTracker.near(level, place.pos(), PICKUP_RANGE)) {
                double distance = Math.sqrt(song.pos().getCenter().distanceToSqr(place.pos().getCenter()));
                float volume = (float) Math.max(0.0, 1.0 - distance / SONG_RANGE);
                ResourceLocation sound = song.song().value().soundEvent().value().getLocation();
                int id = Objects.hash("song", song.pos());
                PickedKey key = new PickedKey(place, id);
                Picked picked = PICKED.get(key);
                if (picked == null || !picked.sound.equals(sound) || picked.songStart != song.startTick()) {
                    if (picked != null) {
                        pickup.hear(new SoundPickups.Heard(SoundPickups.STOP, id, picked.sound, picked.source, 0f, 1f, -1, true));
                    }
                    picked = new Picked(sound, SoundSource.RECORDS, true);
                    picked.songStart = song.startTick();
                    PICKED.put(key, picked);
                    pickup.hear(new SoundPickups.Heard(SoundPickups.START, id, sound, SoundSource.RECORDS, volume, 1f,
                            (int) Math.max(0, now - song.startTick()), true));
                }
                picked.wanted = true;
            }
            if (SoundPickups.hearsPlayback(place)) {
                overhearPicked(place, pickup, now);
            }
        }
        for (Iterator<Map.Entry<PickedKey, Picked>> it = PICKED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<PickedKey, Picked> entry = it.next();
            Picked picked = entry.getValue();
            SoundPickups.Place place = entry.getKey().place();
            SoundPickups.Pickup pickup = relay ? SoundPickups.at(place.dimension(), place.pos()) : null;
            if (!picked.song && !picked.overheard) {
                picked.reporters.values().removeIf(tick -> now - tick > LOOP_TIMEOUT_TICKS);
                picked.wanted = !picked.reporters.isEmpty();
            }
            if (pickup == null || !picked.wanted) {
                if (pickup != null) {
                    pickup.hear(new SoundPickups.Heard(SoundPickups.STOP, entry.getKey().id(), picked.sound, picked.source,
                            0f, 1f, -1, picked.song));
                }
                it.remove();
            } else if (!picked.song && (Math.abs(picked.volume - picked.sentVolume) > 0.04f
                    || Math.abs(picked.pitch - picked.sentPitch) > 0.02f)) {
                pickup.hear(new SoundPickups.Heard(SoundPickups.UPDATE, entry.getKey().id(), picked.sound, picked.source,
                        picked.volume, picked.pitch, -1, false));
                picked.sentVolume = picked.volume;
                picked.sentPitch = picked.pitch;
            }
        }
    }

    /** The radios' songs and loops {@code place}'s pickup overhears: a start for each new one, kept wanted while it plays. */
    private static void overhearPicked(SoundPickups.Place place, SoundPickups.Pickup pickup, long now) {
        for (Kept heard : KEPT.values()) {
            if (!heard.speaker || heard.overheard || heard.dimension != place.dimension()
                    || !overhears(place.dimension(), place.pos(), heard.far, heard.origin)) {
                continue;
            }
            float volume = overheardGain(place.pos(), heard.far) * heard.volume;
            if (volume < MIN_GAIN) {
                continue;
            }
            int id = Objects.hash("overheard", heard.far, heard.key);
            PickedKey key = new PickedKey(place, id);
            Picked picked = PICKED.get(key);
            if (picked == null || !picked.sound.equals(heard.sound)) {
                if (picked != null) {
                    pickup.hear(new SoundPickups.Heard(SoundPickups.STOP, id, picked.sound, picked.source, 0f, 1f, -1, false));
                }
                picked = new Picked(heard.sound, heard.source, false);
                picked.overheard = true;
                picked.sentVolume = volume;
                picked.sentPitch = heard.pitch;
                PICKED.put(key, picked);
                int elapsed = heard.syncStart == NO_SYNC ? -1 : (int) Math.max(0, now - heard.syncStart);
                pickup.hear(new SoundPickups.Heard(SoundPickups.START, id, heard.sound, heard.source, volume, heard.pitch,
                        elapsed, !heard.looping));
            }
            picked.volume = volume;
            picked.pitch = heard.pitch;
            picked.wanted = true;
        }
    }

    private static void sendToTrackers(ServerLevel level, BlockPos pos, TelephoneSoundPacket packet) {
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos), packet);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        lines = List.of();
        SongTracker.clear();
        KEPT.clear();
        PICKED.clear();
        SoundPickups.clearServer();
        TelephoneListeners.clearFeeds();
        RECENT.clear();
        ONCE_BUCKETS.clear();
        REPORT_BUCKETS.clear();
    }

    /**
     * The phone at the other end of {@code phone}'s answered call, when that one agrees
     * (both answered, each naming the other: a wired call's partner, or the radio phone a
     * TeleLink call joined it to); null otherwise.
     */
    @Nullable
    private static BlockPos listener(ServerLevel level, TelephoneNode phone) {
        if (!phone.isCallAnswered()) {
            return null;
        }
        BlockPos partner = phone.isExternalCall() ? phone.voicePartnerPos() : phone.callPartnerPos();
        if (partner == null || !level.isLoaded(partner)) {
            return null;
        }
        TelephoneNode far = TelephoneRegistry.get(level, partner);
        if (far == null || !far.isCallAnswered()) {
            return null;
        }
        BlockPos back = far.isExternalCall() ? far.voicePartnerPos() : far.callPartnerPos();
        return phone.telephonePos().equals(back) ? partner : null;
    }

}
