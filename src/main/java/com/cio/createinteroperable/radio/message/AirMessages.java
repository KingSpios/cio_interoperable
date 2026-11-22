package com.cio.createinteroperable.radio.message;

import com.cio.createinteroperable.radio.ContentKind;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Turns messages on the air into {@link AirContent}, one decoder per protocol. Built in:
 * <ul>
 *     <li>the ComputerCraft CEE Addon's typed audio, {@code {type = "audio", format = "dfpwm", data}}
 *     (a Lua string arrives as a Java string of chars 0-255, one per byte);</li>
 *     <li>TeleLink audio, {@code {k = "audio", a = base64 DFPWM}};</li>
 *     <li>Microcast's sound station: {@code {microcast = 1, k = "snd", e = entries}},
 *     {@code k = "hi"} beacons with {@code np} = what plays now, {@code eos = true} at the end;
 *     entries {@code {o = op, s = sound, v, p, i = id, g = song, t = ticks in, c = category}};</li>
 *     <li>station names: Microcast's {@code st}, a TeleLink caller's label {@code cl}, the call
 *     sign {@code call} (TeleLink, Radiotronic).</li>
 * </ul>
 * A new protocol is one more {@link Decoder} ({@link #register}). Plain Java (no game types), so
 * every decoder is unit-tested ({@code AirMessagesTest}).
 */
public final class AirMessages {

    /** Longest station name kept. */
    public static final int MAX_NAME = 32;

    /** Reads one protocol out of a message, adding what it finds. */
    @FunctionalInterface
    public interface Decoder {
        void decode(Map<?, ?> message, Consumer<AirContent> out);
    }

    private static final List<Decoder> DECODERS = new CopyOnWriteArrayList<>(List.of(
            AirMessages::typedAudio, AirMessages::teleLinkAudio, AirMessages::microcast, AirMessages::stationName));

    private AirMessages() {
    }

    /** Adds a protocol. Mod construction. */
    public static void register(Decoder decoder) {
        DECODERS.add(decoder);
    }

    /** Everything {@code message} carries that some decoder knows; empty for none. */
    public static List<AirContent> decode(Map<?, ?> message) {
        List<AirContent> out = new ArrayList<>(2);
        for (Decoder decoder : DECODERS) {
            decoder.decode(message, out::add);
        }
        return out;
    }

    // --- the built-in protocols ----------------------------------------------------

    static void typedAudio(Map<?, ?> message, Consumer<AirContent> out) {
        if (!"audio".equals(message.get("type")) || !(message.get("format") instanceof String format)
                || !"dfpwm".equalsIgnoreCase(format)) {
            return;
        }
        byte[] data = bytes(message.get("data"));
        if (data != null && data.length > 0) {
            out.accept(new AirContent.Audio(ContentKind.TYPED_AUDIO, data));
        }
    }

    static void teleLinkAudio(Map<?, ?> message, Consumer<AirContent> out) {
        if (!"audio".equals(message.get("k")) || !(message.get("a") instanceof String audio)) {
            return;
        }
        try {
            byte[] data = Base64.getDecoder().decode(audio);
            if (data.length > 0) {
                out.accept(new AirContent.Audio(ContentKind.TELELINK_AUDIO, data));
            }
        } catch (IllegalArgumentException e) {
            // not base64: not audio we can play
        }
    }

    static void microcast(Map<?, ?> message, Consumer<AirContent> out) {
        if (!isMicrocast(message)) {
            return;
        }
        out.accept(new AirContent.SoundStation());
        if ("snd".equals(message.get("k"))) {
            out.accept(new AirContent.Sounds(soundEntries(message.get("e"))));
        } else if ("hi".equals(message.get("k")) && message.get("np") instanceof Map<?, ?> playing) {
            out.accept(new AirContent.NowPlaying(soundEntries(playing)));
        }
        if (Boolean.TRUE.equals(message.get("eos"))) {
            out.accept(new AirContent.EndOfBroadcast());
        }
    }

    static void stationName(Map<?, ?> message, Consumer<AirContent> out) {
        for (String key : new String[]{"st", "cl", "call"}) {
            String name = message.get(key) instanceof String text ? cleanName(text) : null;
            if (name != null) {
                out.accept(new AirContent.StationName(name));
                return;
            }
        }
    }

    /** Whether {@code message} comes from a Microcast station ({@code microcast = 1}). */
    public static boolean isMicrocast(Map<?, ?> message) {
        return message.get("microcast") instanceof Number n && n.intValue() == 1;
    }

    /** {@code text} without control characters, trimmed and cut to {@link #MAX_NAME}; null when nothing is left. */
    @Nullable
    public static String cleanName(@Nullable String text) {
        if (text == null) {
            return null;
        }
        String out = text.replaceAll("\\p{Cntrl}", "").trim();
        if (out.length() > MAX_NAME) {
            out = out.substring(0, MAX_NAME).trim();
        }
        return out.isEmpty() ? null : out;
    }

    /** A sound list (a Lua array: keys 1, 2, ...), in order; entries that make no sense are skipped. */
    static List<AirContent.SoundEntry> soundEntries(Object list) {
        if (!(list instanceof Map<?, ?> entries)) {
            return List.of();
        }
        List<Map.Entry<?, ?>> ordered = new ArrayList<>(entries.entrySet());
        ordered.sort((a, b) -> Double.compare(number(a.getKey(), 0), number(b.getKey(), 0)));
        List<AirContent.SoundEntry> out = new ArrayList<>(ordered.size());
        for (Map.Entry<?, ?> item : ordered) {
            if (item.getValue() instanceof Map<?, ?> entry) {
                AirContent.SoundEntry sound = soundEntry(entry);
                if (sound != null) {
                    out.add(sound);
                }
            }
        }
        return out;
    }

    @Nullable
    private static AirContent.SoundEntry soundEntry(Map<?, ?> entry) {
        AirContent.Op op = entry.get("o") instanceof String name ? op(name) : null;
        if (op == null) {
            return null;
        }
        int id = (int) number(entry.get("i"), 0);
        String sound = entry.get("s") instanceof String name && !name.isBlank() ? name : null;
        if (sound == null && op != AirContent.Op.STOP) {
            return null;
        }
        boolean song = Boolean.TRUE.equals(entry.get("g"));
        long elapsed = entry.get("t") instanceof Number t && t.longValue() >= 0 ? t.longValue() : -1;
        return new AirContent.SoundEntry(op, id, sound, entry.get("c") instanceof String category ? category : null,
                (float) number(entry.get("v"), 1), (float) number(entry.get("p"), 1), song, elapsed);
    }

    @Nullable
    private static AirContent.Op op(String name) {
        return switch (name) {
            case "play" -> AirContent.Op.PLAY;
            case "start" -> AirContent.Op.START;
            case "update" -> AirContent.Op.UPDATE;
            case "stop" -> AirContent.Op.STOP;
            default -> null;
        };
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number n ? n.doubleValue() : fallback;
    }

    @Nullable
    private static byte[] bytes(Object data) {
        if (data instanceof String text) {
            byte[] out = new byte[text.length()];
            for (int i = 0; i < out.length; i++) {
                out[i] = (byte) text.charAt(i);
            }
            return out;
        }
        if (data instanceof byte[] raw) {
            return raw;
        }
        if (data instanceof ByteBuffer buffer) {
            byte[] out = new byte[buffer.remaining()];
            buffer.duplicate().get(out);
            return out;
        }
        return null;
    }
}
