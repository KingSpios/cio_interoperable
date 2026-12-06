package com.cio.createinteroperable.telephone.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.mixin.SoundEngineAccessor;
import com.cio.createinteroperable.mixin.SoundManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import com.cio.createinteroperable.telephone.SoundPickups;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import com.cio.createinteroperable.telephone.TelephoneSoundPacket;
import com.cio.createinteroperable.telephone.TelephoneSoundRelay;
import com.cio.createinteroperable.telephone.TelephoneSoundReportPacket;

/**
 * The client half of {@link TelephoneSoundRelay}.
 *
 * <p>Playing: sounds the server sends ({@link TelephoneSoundPacket}) come out of the phone
 * as {@link PhoneLineSound}s; the long-lived ones (jukebox songs, machine loops) are kept by
 * (phone, key) so they can be changed and stopped, and stop by themselves once the phone's
 * chunk is no longer loaded here.</p>
 *
 * <p>Hearing: every sound this client plays passes {@link #onPlaySound}. One the server
 * didn't send (a client-only machine sound) within {@link TelephoneSoundRelay#PICKUP_RANGE}
 * of a phone this client sees on an answered call, or of a live microphone
 * ({@link SoundPickups}), is reported to the server; a loop is
 * reported again every {@link #KEEP_EVERY_TICKS} while it plays, then its end. Loops are
 * followed even while silent: many machines start theirs at volume 0 and turn it up as
 * they run (Power Grid's alarm bell, generator rotor and transformer hum). Loops that were
 * already playing when the call was answered are found by looking through what the sound
 * engine is playing ({@code mixin.SoundEngineAccessor}) every {@link #KEEP_EVERY_TICKS}. A
 * loop's reports say how long it has been playing here, so the far phone can start it at
 * the same point (see {@link #STARTED}). Songs (jukebox and the like) are the server's.
 * Sounds with no place of their own (a block's menu clicking: Let's Do Candlelight's
 * typewriter) are heard at the player, while a screen is open.</p>
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class TelephoneSoundClient {
    private static final int KEEP_EVERY_TICKS = 10;
    /** Sound categories that are the player's own (music, menus) or everywhere (weather, mood). */
    private static final Set<SoundSource> NOT_HEARD = Set.of(SoundSource.MASTER, SoundSource.MUSIC,
            SoundSource.AMBIENT, SoundSource.WEATHER, SoundSource.VOICE);

    private record Key(BlockPos phone, int key) {
    }

    /** A client-only loop near a phone, reported while it plays. */
    private static final class Loop {
        final BlockPos phone;
        int age;

        Loop(BlockPos phone) {
            this.phone = phone;
        }
    }

    /**
     * Places that hear: the phones this client sees on an answered call, or the live
     * microphones ({@link SoundPickups}). A sound is reported to the nearest of each kind,
     * so a phone on a call never takes a microphone's sounds, nor the other way round.
     */
    private static final class Hearers {
        List<BlockPos> places = List.of();
        /** Client-only loops near one of them, reported while they play. */
        final Map<SoundInstance, Loop> loops = new IdentityHashMap<>();
    }

    private static final Map<Key, PhoneLineSound> KEPT = new HashMap<>();
    /** Refreshed every tick. */
    private static final Hearers PHONES = new Hearers();
    private static final Hearers PICKUPS = new Hearers();
    private static final List<Hearers> HEARERS = List.of(PHONES, PICKUPS);
    /**
     * When each loop this client played started, in {@link #ticks}: how far into it a far
     * phone should start. Weak, so finished sounds go (sound instances compare by identity).
     */
    private static final Map<SoundInstance, Long> STARTED = new WeakHashMap<>();
    /** Client ticks while a world is open and the game isn't paused. */
    private static long ticks;
    /** The sound events of every jukebox song, for telling a song from other sounds. */
    @Nullable
    private static Set<ResourceLocation> songSounds;
    @Nullable
    private static ClientLevel songSoundsLevel;
    /** True while the client plays a sound the server sent it (set by {@code mixin.ClientPacketListenerSoundMixin}). */
    private static boolean fromServer;
    private static boolean listening;

    private TelephoneSoundClient() {
    }

    public static void serverSound(boolean playing) {
        fromServer = playing;
    }

    public static void handle(TelephoneSoundPacket packet) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        Key key = new Key(packet.phone().immutable(), packet.key());
        switch (packet.op()) {
            case TelephoneSoundPacket.ONCE -> sounds.play(create(packet, false));
            case TelephoneSoundPacket.START -> {
                PhoneLineSound old = KEPT.remove(key);
                if (old != null) {
                    sounds.stop(old);
                }
                PhoneLineSound sound = create(packet, true);
                KEPT.put(key, sound);
                sounds.play(sound);
            }
            case TelephoneSoundPacket.UPDATE -> {
                PhoneLineSound sound = KEPT.get(key);
                if (sound != null) {
                    sound.setLevels(packet.volume(), packet.pitch());
                }
            }
            case TelephoneSoundPacket.STOP -> {
                PhoneLineSound sound = KEPT.remove(key);
                if (sound != null) {
                    sounds.stop(sound);
                }
            }
            default -> {
            }
        }
    }

    private static PhoneLineSound create(TelephoneSoundPacket packet, boolean kept) {
        return new PhoneLineSound(packet.sound(), packet.source(), packet.volume(), packet.pitch(), packet.seed(),
                packet.phone(), packet.looping(), packet.offsetTicks(), TelephoneSoundPacket.qualityOf(packet.filter()), kept);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        SoundManager sounds = minecraft.getSoundManager();
        if (!listening) {
            sounds.addListener(TelephoneSoundClient::onPlaySound);
            listening = true;
        }
        if (level == null) {
            KEPT.values().forEach(sounds::stop);
            KEPT.clear();
            for (Hearers hearers : HEARERS) {
                hearers.loops.clear();
                hearers.places = List.of();
            }
            TelephoneKeypad.clear();
            return;
        }
        if (!minecraft.isPaused()) {
            ticks++;
        }
        TelephoneKeypad.tick();
        PHONES.places = findAnsweredPhones(level);
        PICKUPS.places = SoundPickups.clientLive(level);
        if (level.getGameTime() % KEEP_EVERY_TICKS == 0) {
            for (Hearers hearers : HEARERS) {
                if (!hearers.places.isEmpty()) {
                    findPlayingLoops(sounds, hearers);
                }
            }
        }

        // Long-lived sounds whose phone went out of sight (the server stops them for those still near),
        // or whose phone / radio is gone (should the server's stop never arrive).
        for (Iterator<Map.Entry<Key, PhoneLineSound>> it = KEPT.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Key, PhoneLineSound> entry = it.next();
            if (!level.isLoaded(entry.getKey().phone()) || level.getBlockState(entry.getKey().phone()).isAir()
                    || entry.getValue().isStopped()
                    || (entry.getValue().getSound() != null && !sounds.isActive(entry.getValue()))) {
                sounds.stop(entry.getValue());
                it.remove();
            }
        }

        for (Hearers hearers : HEARERS) {
            for (Iterator<Map.Entry<SoundInstance, Loop>> it = hearers.loops.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<SoundInstance, Loop> entry = it.next();
                SoundInstance sound = entry.getKey();
                Loop loop = entry.getValue();
                if (++loop.age % KEEP_EVERY_TICKS != 0) {
                    continue;
                }
                boolean playing = sounds.isActive(sound)
                        && !(sound instanceof TickableSoundInstance tickable && tickable.isStopped());
                if (playing && hearers.places.contains(loop.phone)) {
                    // Silent for now (wound down, or not yet up): kept going at 0 until it is heard again.
                    report(TelephoneSoundReportPacket.KEEP, loop.phone, sound, gainAt(loop.phone, sound), at(sound));
                } else {
                    report(TelephoneSoundReportPacket.STOP, loop.phone, sound, 0f, at(sound));
                    it.remove();
                }
            }
        }
    }

    /** Loops the sound engine is already playing near one of {@code hearers}, that it doesn't follow yet. */
    private static void findPlayingLoops(SoundManager sounds, Hearers hearers) {
        List<SoundInstance> playing = new ArrayList<>(
                ((SoundEngineAccessor) ((SoundManagerAccessor) sounds).cio$soundEngine()).cio$instanceToChannel().keySet());
        for (SoundInstance sound : playing) {
            if ((sound.isLooping() || sound instanceof TickableSoundInstance) && !hearers.loops.containsKey(sound)
                    && sound.getSound() != null && hearable(sound)) {
                BlockPos place = nearest(hearers, new Vec3(sound.getX(), sound.getY(), sound.getZ()));
                if (place != null && !isSong(sound)) {
                    hearers.loops.put(sound, new Loop(place));
                    report(TelephoneSoundReportPacket.KEEP, place, sound, gainAt(place, sound), at(sound));
                }
            }
        }
    }

    /** A sound out in the world that a phone could pick up (not the player's own music, menus or weather, nor a phone's). */
    private static boolean hearable(SoundInstance sound) {
        return !(sound instanceof PhoneLineSound) && !(sound instanceof TelephoneDialTone)
                && !(sound instanceof TelephoneKeypad.Tone) && !sound.isRelative()
                && sound.getAttenuation() != SoundInstance.Attenuation.NONE && !NOT_HEARD.contains(sound.getSource());
    }

    /** Every sound this client plays (a {@code SoundEventListener}). */
    private static void onPlaySound(SoundInstance sound, WeighedSoundEvents events, float range) {
        boolean loop = sound.isLooping() || sound instanceof TickableSoundInstance;
        if (loop) {
            STARTED.putIfAbsent(sound, ticks);
        }
        if (fromServer || (PHONES.places.isEmpty() && PICKUPS.places.isEmpty())) {
            return;
        }
        if (!Float.isFinite(range)) {
            onPlacelessSound(sound);
            return;
        }
        if (!hearable(sound)) {
            return;
        }
        Vec3 at = at(sound);
        for (Hearers hearers : HEARERS) {
            BlockPos place = hearers.loops.containsKey(sound) ? null : nearest(hearers, at);
            if (place == null || isSong(sound)) {
                continue;
            }
            float gain = gainAt(place, sound);
            if (loop) {
                // Followed even if it starts silent: machines turn their loops up as they run.
                hearers.loops.put(sound, new Loop(place));
                report(TelephoneSoundReportPacket.KEEP, place, sound, gain, at);
            } else if (gain > 0f) {
                report(TelephoneSoundReportPacket.ONCE, place, sound, gain, at);
            }
        }
    }

    /**
     * A sound with no place in the world (played at the listener): heard at the player while
     * they work a block's screen near a phone, e.g. a typewriter's keys. Not the game's own
     * pop-ups (toasts), nor anything with no screen open.
     */
    private static void onPlacelessSound(SoundInstance sound) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null || minecraft.player == null || sound.isLooping()
                || sound instanceof PhoneLineSound || sound instanceof TelephoneKeypad.Tone
                || sound.getSource() == SoundSource.MUSIC || sound.getLocation().getPath().startsWith("ui.toast")) {
            return;
        }
        Vec3 at = minecraft.player.getEyePosition();
        if (sound.getSound() == null) {
            return;
        }
        for (Hearers hearers : HEARERS) {
            BlockPos place = nearest(hearers, at);
            if (place == null) {
                continue;
            }
            double distance = Math.sqrt(place.getCenter().distanceToSqr(at));
            float gain = (float) (Math.min(1f, sound.getVolume()) * (1.0 - distance / TelephoneSoundRelay.PICKUP_RANGE));
            if (gain > 0f) {
                report(TelephoneSoundReportPacket.ONCE, place, sound, gain, at);
            }
        }
    }

    private static Vec3 at(SoundInstance sound) {
        return new Vec3(sound.getX(), sound.getY(), sound.getZ());
    }

    private static void report(int op, BlockPos phone, SoundInstance sound, float gain, Vec3 at) {
        boolean loop = sound.isLooping() || sound instanceof TickableSoundInstance;
        Long started = loop ? STARTED.get(sound) : null;
        PacketDistributor.sendToServer(new TelephoneSoundReportPacket(op, phone, sound.getLocation(), sound.getSource(),
                gain, sound.getPitch(), at, loop, started == null ? -1 : (int) Math.max(0, ticks - started)));
    }

    /** A sound coming out of a phone that starts part-way (synced): its sound engine source seeks there. */
    @SubscribeEvent
    static void onSourcePlay(PlaySoundSourceEvent event) {
        if (event.getSound() instanceof PhoneLineSound sound && sound.offsetTicks() > 0) {
            PhoneLineSound.seek(event.getChannel(), sound.offsetTicks() / 20f, sound.isLooping());
        }
    }

    /** How loud {@code sound} is at {@code phone}: Minecraft's linear fall-off over its range. */
    private static float gainAt(BlockPos phone, SoundInstance sound) {
        if (sound.getSound() == null) {
            return 0f;
        }
        float volume = sound.getVolume();
        double range = Math.max(volume, 1f) * sound.getSound().getAttenuationDistance();
        double distance = Math.sqrt(phone.getCenter().distanceToSqr(sound.getX(), sound.getY(), sound.getZ()));
        if (distance > TelephoneSoundRelay.PICKUP_RANGE || distance >= range) {
            return 0f;
        }
        return (float) (Math.min(1f, volume) * (1.0 - distance / range));
    }

    @Nullable
    private static BlockPos nearest(Hearers hearers, Vec3 at) {
        BlockPos best = null;
        double bestDistance = TelephoneSoundRelay.PICKUP_RANGE * TelephoneSoundRelay.PICKUP_RANGE;
        for (BlockPos phone : hearers.places) {
            double distance = phone.getCenter().distanceToSqr(at);
            if (distance <= bestDistance) {
                best = phone;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * A jukebox song, from a jukebox or any block that plays songs the same way (the server
     * relays those itself, from where the song is: {@link SongTracker}).
     */
    private static boolean isSong(SoundInstance sound) {
        ClientLevel level = Minecraft.getInstance().level;
        if (sound.getSource() != SoundSource.RECORDS || sound.isLooping() || level == null) {
            return false;
        }
        if (songSounds == null || songSoundsLevel != level) {
            Set<ResourceLocation> found = new HashSet<>();
            level.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG)
                    .forEach(song -> found.add(song.soundEvent().value().getLocation()));
            songSounds = found;
            songSoundsLevel = level;
        }
        return songSounds.contains(sound.getLocation());
    }

    private static List<BlockPos> findAnsweredPhones(ClientLevel level) {
        List<BlockPos> out = new ArrayList<>();
        try {
            for (TelephoneNode phone : TelephoneRegistry.clientPhones()) {
                if (phone instanceof BlockEntity be && be.getLevel() == level && phone.isCallAnswered()) {
                    out.add(phone.telephonePos().immutable());
                }
            }
        } catch (ConcurrentModificationException e) {
            // Singleplayer's server thread changed the shared registry mid-walk: keep last tick's.
            return PHONES.places;
        }
        return out;
    }
}
