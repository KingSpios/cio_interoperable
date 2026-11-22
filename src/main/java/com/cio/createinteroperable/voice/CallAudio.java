package com.cio.createinteroperable.voice;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.compat.Mods;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Telephone call audio for computers, as 48&nbsp;kHz mono PCM, on an answered call:
 * <ul>
 *     <li>{@link #EARPIECE}: what a phone's earpiece hears (the voices
 *     {@link CioVoicechatPlugin} relays to it from the far phone, decoded);</li>
 *     <li>{@link #MIC}: what its mouthpiece picks up (voices around the phone,
 *     the ones it relays to the far end);</li>
 *     <li>{@link #SENT}: audio a computer feeds into the line, played out of the
 *     phone at the other end exactly like a caller's voice;</li>
 *     <li>{@link #PLAYED}: audio a computer plays out of the phone itself, as if
 *     it came down the line. On an external call (the far end is a computer, e.g.
 *     a radio link) this and {@link #MIC} are the whole call.</li>
 * </ul>
 * Voice is decoded only for a phone a computer is attached to, or has read from
 * in the last few seconds.
 *
 * <p>Keyed by phone ({@link #key}), the same key {@link VoiceLink} uses. Written
 * from Simple Voice Chat's threads and read from CC: Tweaked's computer threads,
 * so every buffer is guarded by its own lock. Holds no type of either mod; it
 * only ever fills while Simple Voice Chat is installed.</p>
 */
public final class CallAudio {

    public static final int SAMPLE_RATE = 48_000;
    /** One Simple Voice Chat frame: 20 ms. */
    static final int FRAME_SAMPLES = 960;
    /** Audio a computer may have queued, either way. */
    public static final int MAX_QUEUED = SAMPLE_RATE * 3;

    /** What each phone's earpiece hears. */
    public static final Taps EARPIECE = new Taps();
    /** What each phone's mouthpiece picks up. */
    public static final Taps MIC = new Taps();
    /**
     * The same, a separate copy for a phone's own radio broadcast of its call (radio phones,
     * interconnects): reading one copy never takes samples from the other, so a computer reading
     * {@link #MIC} hears everything while the call also goes on the air.
     */
    public static final Taps MIC_ON_AIR = MIC.copy();
    /** Computer audio sent down each phone's line, to the far end. */
    public static final Queues SENT = new Queues();
    /** Computer audio played out of each phone itself. */
    public static final Queues PLAYED = new Queues();

    /**
     * A phone's mouthpiece on an answered call, for audio played aloud near it
     * ({@link #overheard}): {@code radius} as for voices; {@code downLine} when its call has a far
     * phone to play it out of (else only its taps hear it: an external call, a radio's air);
     * {@code partners} the phones on its call, whose audio is never sent back to them.
     */
    record Mouth(ResourceKey<Level> dimension, BlockPos phone, double radius, boolean downLine, Set<BlockPos> partners) {
    }

    private static volatile List<Mouth> mouths = List.of();

    private CallAudio() {
    }

    /** The phone at {@code pos}. */
    public static String key(ResourceKey<Level> dimension, BlockPos pos) {
        return key(dimension, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    /** The phone whose centre is at x, y, z. */
    static String key(ResourceKey<Level> dimension, double x, double y, double z) {
        return dimension.location() + "|" + Math.floor(x) + "|" + Math.floor(y) + "|" + Math.floor(z);
    }

    /** The phones on a call now ({@code VoiceCallTracker}, server thread). */
    static void setMouths(List<Mouth> now) {
        mouths = now;
    }

    /** Whether a phone on a call (other than {@code origin}'s call) would overhear audio played at x, y, z. */
    static boolean overheardNear(ResourceKey<Level> dimension, double x, double y, double z, @Nullable BlockPos origin) {
        for (Mouth mouth : mouths) {
            if (overhears(mouth, dimension, x, y, z, origin)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code pcm} played aloud at {@code at} (a radio, a speaker; {@code source} names the stream,
     * {@code origin} the phone whose call it carries, or null): every phone on a call within
     * earshot picks it up as it would a voice there, down its line to the far phone
     * ({@link #SENT}) and into its mouthpiece taps ({@link #MIC}, so its own broadcast and
     * computers hear it). Never a call's own audio back into it. Any thread.
     */
    public static void overheard(ResourceKey<Level> dimension, BlockPos at, @Nullable BlockPos origin, Object source,
                                 short[] pcm) {
        overheard(dimension, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, origin, source, pcm);
    }

    static void overheard(ResourceKey<Level> dimension, double x, double y, double z, @Nullable BlockPos origin,
                          Object source, short[] pcm) {
        for (Mouth mouth : mouths) {
            if (!overhears(mouth, dimension, x, y, z, origin)) {
                continue;
            }
            String phone = key(mouth.dimension(), mouth.phone());
            String name = "overheard|" + key(dimension, x, y, z) + "|" + source;
            if (mouth.downLine()) {
                SENT.offer(phone, name, pcm);
            }
            if (MIC.wanted(phone)) {
                MIC.hear(phone, UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), pcm);
            }
        }
    }

    private static boolean overhears(Mouth mouth, ResourceKey<Level> dimension, double x, double y, double z,
                                     @Nullable BlockPos origin) {
        if (mouth.dimension() != dimension) {
            return false;
        }
        double dx = x - (mouth.phone().getX() + 0.5);
        double dy = y - (mouth.phone().getY() + 0.5);
        double dz = z - (mouth.phone().getZ() + 0.5);
        double distanceSqr = dx * dx + dy * dy + dz * dz;
        // Its own position (a radio phone's own speaker) is the phone's earpiece, not a sound near it.
        if (distanceSqr < 0.25 || distanceSqr > mouth.radius() * mouth.radius()) {
            return false;
        }
        return origin == null || !origin.equals(mouth.phone()) && !mouth.partners().contains(origin);
    }

    /** True when call audio can flow at all: Simple Voice Chat installed and the voice relay on. */
    public static boolean available() {
        return Mods.SIMPLE_VOICE_CHAT.present() && CIOConfig.VOICE_RELAY.get();
    }

    /** Simple Voice Chat stopped: forget every buffered sample. */
    static void clear() {
        EARPIECE.clear();
        MIC.clear();
        MIC_ON_AIR.clear();
        SENT.clear();
        PLAYED.clear();
        mouths = List.of();
    }

    // --- decoded voice, per phone -------------------------------------------

    /** Decoded voice reaching each phone, one bounded buffer per talker, mixed on read. */
    public static final class Taps {
        /** Kept per talker before the oldest is dropped. */
        private static final int MAX_HELD = SAMPLE_RATE * 2;
        /** A read keeps decoding going this long without an attached computer. */
        private static final long READ_KEEPS_TAP_MS = 5_000L;
        /** At most one "audio arrived" notification per phone this often. */
        private static final long NOTIFY_GAP_MS = 50L;

        private final Map<String, Tap> taps = new ConcurrentHashMap<>();
        /** Copies fed with the same audio, each read on its own ({@link #copy}). */
        private final List<Taps> copies = new CopyOnWriteArrayList<>();

        private Taps() {
        }

        /** A copy fed everything this tap hears, read independently. */
        Taps copy() {
            Taps copy = new Taps();
            copies.add(copy);
            return copy;
        }

        /** A computer attached to {@code phone}: keep decoding, and run {@code onAudio} when some arrives. */
        public void listen(String phone, Runnable onAudio) {
            tap(phone).listeners.add(onAudio);
        }

        public void unlisten(String phone, Runnable onAudio) {
            Tap tap = taps.get(phone);
            if (tap != null) {
                tap.listeners.remove(onAudio);
            }
        }

        /** Whether anyone wants {@code phone}'s audio decoded right now, here or in a copy. */
        boolean wanted(String phone) {
            if (wantedHere(phone)) {
                return true;
            }
            for (Taps copy : copies) {
                if (copy.wantedHere(phone)) {
                    return true;
                }
            }
            return false;
        }

        private boolean wantedHere(String phone) {
            Tap tap = taps.get(phone);
            return tap != null && (!tap.listeners.isEmpty()
                    || System.currentTimeMillis() - tap.readAt < READ_KEEPS_TAP_MS);
        }

        /** {@code pcm} from {@code talker} reached {@code phone}. */
        void hear(String phone, UUID talker, short[] pcm) {
            for (Taps copy : copies) {
                if (copy.wantedHere(phone)) {
                    copy.hear(phone, talker, pcm);
                }
            }
            if (!copies.isEmpty() && !wantedHere(phone)) {
                return; // only a copy wants it: don't pile it up here for nobody
            }
            Tap tap = tap(phone);
            boolean notify;
            synchronized (tap) {
                tap.talkers.computeIfAbsent(talker, t -> new Samples(MAX_HELD)).push(pcm, true);
                long now = System.currentTimeMillis();
                notify = now - tap.notifiedAt >= NOTIFY_GAP_MS;
                if (notify) {
                    tap.notifiedAt = now;
                }
            }
            if (notify) {
                for (Runnable listener : tap.listeners) {
                    listener.run();
                }
            }
        }

        /** Up to {@code max} samples, every talker mixed, oldest first; null when nothing is waiting. */
        public short[] read(String phone, int max) {
            Tap tap = tap(phone);
            tap.readAt = System.currentTimeMillis();
            synchronized (tap) {
                int length = Math.min(tap.longest(), max);
                if (length <= 0) {
                    return null;
                }
                int[] mix = new int[length];
                List<UUID> drained = new ArrayList<>();
                for (Map.Entry<UUID, Samples> talker : tap.talkers.entrySet()) {
                    Samples s = talker.getValue();
                    int n = Math.min(length, s.size());
                    for (int i = 0; i < n; i++) {
                        mix[i] += s.pop();
                    }
                    if (s.size() == 0) {
                        drained.add(talker.getKey());
                    }
                }
                drained.forEach(tap.talkers::remove);
                short[] out = new short[length];
                for (int i = 0; i < length; i++) {
                    out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, mix[i]));
                }
                return out;
            }
        }

        /** Samples waiting to be read from {@code phone}. */
        public int waiting(String phone) {
            Tap tap = taps.get(phone);
            if (tap == null) {
                return 0;
            }
            synchronized (tap) {
                return tap.longest();
            }
        }

        private Tap tap(String phone) {
            return taps.computeIfAbsent(phone, p -> new Tap());
        }

        private void clear() {
            for (Tap tap : taps.values()) {
                synchronized (tap) {
                    tap.talkers.clear();
                }
            }
        }

        private static final class Tap {
            final Map<UUID, Samples> talkers = new LinkedHashMap<>();
            final List<Runnable> listeners = new CopyOnWriteArrayList<>();
            volatile long readAt;
            long notifiedAt;

            int longest() {
                int length = 0;
                for (Samples s : talkers.values()) {
                    length = Math.max(length, s.size());
                }
                return length;
            }
        }
    }

    // --- computer audio, per phone ------------------------------------------

    /**
     * Audio computers queue per phone, drained 20 ms at a time by the voice plugin. Each
     * source has its own queue and they play at once, mixed: two radio stations on one
     * channel are heard over each other, not one after the other.
     */
    public static final class Queues {
        private final Map<String, Mix> queues = new ConcurrentHashMap<>();

        private Queues() {
        }

        /** Queues {@code pcm} for {@code phone}. False, and nothing queued, when it won't fit. */
        public boolean offer(String phone, short[] pcm) {
            return offer(phone, "", pcm);
        }

        /** Queues {@code pcm} for {@code phone} from {@code source}, mixed with every other source's. */
        public boolean offer(String phone, Object source, short[] pcm) {
            Mix mix = queues.computeIfAbsent(phone, p -> new Mix());
            synchronized (mix) {
                Samples queue = mix.sources.computeIfAbsent(source, s -> new Samples(MAX_QUEUED));
                if (queue.size() + pcm.length > MAX_QUEUED) {
                    return false;
                }
                queue.push(pcm, false);
                return true;
            }
        }

        /** Samples still queued for {@code phone} (its longest source). */
        public int waiting(String phone) {
            Mix mix = queues.get(phone);
            if (mix == null) {
                return 0;
            }
            synchronized (mix) {
                return mix.longest();
            }
        }

        /** Drops what {@code phone} still had queued. */
        public void drop(String phone) {
            queues.remove(phone);
        }

        /** Phones with something queued. */
        Set<String> phones() {
            return queues.keySet();
        }

        /** The next 20 ms for {@code phone}, every source mixed, zero-padded at the end; null when nothing is queued. */
        short[] nextFrame(String phone) {
            Mix mix = queues.get(phone);
            if (mix == null) {
                return null;
            }
            synchronized (mix) {
                if (mix.longest() == 0) {
                    return null;
                }
                int[] sum = new int[FRAME_SAMPLES];
                for (var it = mix.sources.values().iterator(); it.hasNext(); ) {
                    Samples queue = it.next();
                    for (int i = 0; i < FRAME_SAMPLES && queue.size() > 0; i++) {
                        sum[i] += queue.pop();
                    }
                    if (queue.size() == 0) {
                        it.remove();
                    }
                }
                short[] frame = new short[FRAME_SAMPLES];
                for (int i = 0; i < FRAME_SAMPLES; i++) {
                    frame[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sum[i]));
                }
                return frame;
            }
        }

        private void clear() {
            queues.clear();
        }

        private static final class Mix {
            final Map<Object, Samples> sources = new LinkedHashMap<>();

            int longest() {
                int length = 0;
                for (Samples s : sources.values()) {
                    length = Math.max(length, s.size());
                }
                return length;
            }
        }
    }

    /** A bounded FIFO of samples. Not thread-safe: callers hold its owner's lock. */
    private static final class Samples {
        private final short[] ring;
        private int head;
        private int size;

        Samples(int capacity) {
            ring = new short[capacity];
        }

        int size() {
            return size;
        }

        /** Appends {@code pcm}; past capacity, drops the oldest when {@code dropOldest}, else the overflow. */
        void push(short[] pcm, boolean dropOldest) {
            for (short sample : pcm) {
                if (size == ring.length) {
                    if (!dropOldest) {
                        return;
                    }
                    head = (head + 1) % ring.length;
                    size--;
                }
                ring[(head + size) % ring.length] = sample;
                size++;
            }
        }

        short pop() {
            short sample = ring[head];
            head = (head + 1) % ring.length;
            size--;
            return sample;
        }
    }
}
