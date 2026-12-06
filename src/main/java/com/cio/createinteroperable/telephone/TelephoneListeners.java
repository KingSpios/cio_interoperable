package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.voice.CallAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Listeners beyond a call's two phones: anything that plays what a phone on a call sends
 * (a radio receiver tuned to a Radio Telephone's channel). Published on the server thread
 * by whatever finds them (radio reception, {@code radio.reception.RadioReception}),
 * read on the server thread by the sound relay ({@link TelephoneSoundRelay}) and the
 * voice relay's call snapshot. Neither knows what a listener is: just where the sound
 * comes from, where it comes out, and how loud.
 *
 * <p>Two publishers: radio reception ({@link #publish}, all at once) and sources wired straight
 * to speakers ({@link #feed}, one source at a time: the Microphone). {@link #listeners} and
 * {@link #speakers} are both together.</p>
 */
public final class TelephoneListeners {

    /**
     * What is heard around the phone at {@code from} also comes out at {@code to}, at
     * {@code gain} (0-1) and {@code quality} ({@link PhoneLineFilter#FULL}, or
     * {@link PhoneLineFilter#POOR} for a radio a channel off).
     */
    public record Listener(ResourceKey<Level> dimension, BlockPos from, BlockPos to, float gain, float quality) {
    }

    /**
     * A place that plays audio of its own (radio programmes, see {@code voice.CallAudio#PLAYED}):
     * a speaker at {@code pos}; {@code poor} while it only hears a channel off (it hisses).
     */
    public record Speaker(ResourceKey<Level> dimension, BlockPos pos, boolean poor) {
    }

    private static volatile List<Listener> listeners = List.of();
    private static volatile List<Speaker> speakers = List.of();
    private record Source(ResourceKey<Level> dimension, BlockPos from) {
    }

    /** Server thread: what each wired source feeds, and the same as the lists the readers see. */
    private static final Map<Source, List<BlockPos>> WIRED = new LinkedHashMap<>();
    private static volatile List<Listener> wiredListeners = List.of();
    private static volatile List<Speaker> wiredSpeakers = List.of();
    /** Told when a listener is silenced (the radio receivers drop it from their own state). */
    private static final List<BiConsumer<ServerLevel, BlockPos>> SILENCERS = new CopyOnWriteArrayList<>();

    private TelephoneListeners() {
    }

    /** {@code silencer} runs whenever {@link #silence} does. */
    public static void onSilence(BiConsumer<ServerLevel, BlockPos> silencer) {
        SILENCERS.add(silencer);
    }

    /**
     * Whatever comes out at {@code pos} stops now, not at the next refresh: it lost power.
     * Drops it as a listener and a speaker, stops the sounds playing there and the audio
     * queued for it, and tells whoever published it. Server thread.
     */
    public static void silence(ServerLevel level, BlockPos pos) {
        ResourceKey<Level> dimension = level.dimension();
        listeners = listeners.stream().filter(l -> l.dimension() != dimension || !l.to().equals(pos)).toList();
        speakers = speakers.stream().filter(s -> s.dimension() != dimension || !s.pos().equals(pos)).toList();
        wiredListeners = wiredListeners.stream().filter(l -> l.dimension() != dimension || !l.to().equals(pos)).toList();
        wiredSpeakers = wiredSpeakers.stream().filter(s -> s.dimension() != dimension || !s.pos().equals(pos)).toList();
        TelephoneSoundRelay.stopAt(level, pos);
        CallAudio.PLAYED.drop(CallAudio.key(dimension, pos));
        SILENCERS.forEach(silencer -> silencer.accept(level, pos));
    }

    /** Whether something plays audio at {@code pos} right now (a radio receiver that is on and powered). */
    public static boolean isSpeaker(ResourceKey<Level> dimension, BlockPos pos) {
        for (Speaker speaker : speakers()) {
            if (speaker.dimension() == dimension && speaker.pos().equals(pos)) {
                return true;
            }
        }
        return false;
    }

    public static void publish(List<Listener> listeners, List<Speaker> speakers) {
        TelephoneListeners.listeners = List.copyOf(listeners);
        TelephoneListeners.speakers = List.copyOf(speakers);
    }

    public static List<Listener> listeners() {
        return join(listeners, wiredListeners);
    }

    public static List<Speaker> speakers() {
        return join(speakers, wiredSpeakers);
    }

    /**
     * What is heard around {@code from} comes out of each of {@code to}, until the next call for
     * {@code from}; an empty list stops it (the relays drop it within a few ticks). Call it again
     * now and then while it lasts, so a speaker that was {@link #silence}d comes back. Server thread.
     */
    public static void feed(ServerLevel level, BlockPos from, List<BlockPos> to) {
        Source source = new Source(level.dimension(), from.immutable());
        if (to.isEmpty()) {
            if (WIRED.remove(source) == null) {
                return;
            }
        } else {
            WIRED.put(source, List.copyOf(to));
        }
        List<Listener> nowListeners = new ArrayList<>();
        List<Speaker> nowSpeakers = new ArrayList<>();
        WIRED.forEach((key, fed) -> {
            for (BlockPos speaker : fed) {
                nowListeners.add(new Listener(key.dimension(), key.from(), speaker, 1f, PhoneLineFilter.FULL));
                nowSpeakers.add(new Speaker(key.dimension(), speaker, false));
            }
        });
        wiredListeners = List.copyOf(nowListeners);
        wiredSpeakers = List.copyOf(nowSpeakers);
    }

    static void clearFeeds() {
        WIRED.clear();
        wiredListeners = List.of();
        wiredSpeakers = List.of();
    }

    private static <T> List<T> join(List<T> first, List<T> second) {
        if (second.isEmpty()) {
            return first;
        }
        List<T> out = new ArrayList<>(first);
        out.addAll(second);
        return out;
    }
}
