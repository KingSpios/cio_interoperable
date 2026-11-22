package com.cio.createinteroperable.radio.message;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sound picked up by a CIO station, as the network's own audio messages: the ComputerCraft CEE
 * Addon's typed audio, {@code {type = "audio", format = "dfpwm", stream, seq, data, volume}},
 * 0.2 s of DFPWM (48 kHz) each, silent stretches skipped, and a closing {@code eos = true}.
 * What the addon's own computers, speakers and repeaters take from a Microphone broadcast, so
 * they take this the same way. {@code data} is a string of chars 0-255, one per byte, as a Lua
 * string arrives in Java. One stream per broadcast; not thread-safe.
 */
public final class TypedAudioStream {
    /** Samples per message: 0.2 s at 48 kHz. */
    public static final int CHUNK = 9600;
    /** A part-filled message goes out after this long without more sound (ticks). */
    private static final int FLUSH_TICKS = 10;
    /** Below this peak (of +-127) a message is silence and isn't sent. */
    private static final int SILENCE = 3;
    /** Never hold more than this much waiting (a stalled sender doesn't pile up seconds of sound). */
    private static final int MAX_HELD = CHUNK * 10;

    private final String stream;
    private final Dfpwm.Encoder encoder = new Dfpwm.Encoder();
    private int[] held = new int[CHUNK * 2];
    private int length;
    private long lastOut;
    private long seq;
    private boolean sentAny;

    /** {@code stream} names the broadcast (receivers keep one stream's messages together). */
    public TypedAudioStream(String stream) {
        this.stream = stream;
    }

    /**
     * Adds 16-bit samples picked up since the last call ({@code pcm} may be null: nothing new) and
     * returns the messages now ready to go on the air, in order.
     */
    public List<Map<String, Object>> push(short[] pcm, long now) {
        if (pcm != null && pcm.length > 0) {
            if (length + pcm.length > MAX_HELD) {
                length = 0;
            }
            if (held.length < length + pcm.length) {
                held = Arrays.copyOf(held, Math.max(held.length * 2, length + pcm.length));
            }
            for (short sample : pcm) {
                held[length++] = sample >> 8;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>(1);
        while (length >= CHUNK || (length > 0 && now - lastOut >= FLUSH_TICKS)) {
            int n = Math.min(CHUNK, length);
            int[] chunk = Arrays.copyOf(held, n);
            System.arraycopy(held, n, held, 0, length - n);
            length -= n;
            lastOut = now;
            int peak = 0;
            for (int v : chunk) {
                peak = Math.max(peak, Math.abs(v));
            }
            if (peak >= SILENCE) {
                out.add(message(latin1(encoder.encode(chunk))));
                sentAny = true;
            }
        }
        return out;
    }

    /** The closing message, or null when nothing was ever sent. */
    public Map<String, Object> end() {
        if (!sentAny) {
            return null;
        }
        Map<String, Object> message = message("U".repeat(16)); // DFPWM silence: 0x55 bytes
        message.put("eos", true);
        return message;
    }

    private Map<String, Object> message(String data) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "audio");
        message.put("format", "dfpwm");
        message.put("stream", stream);
        message.put("seq", (double) ++seq);
        message.put("volume", 1.0);
        message.put("data", data);
        return message;
    }

    private static String latin1(byte[] bytes) {
        char[] chars = new char[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            chars[i] = (char) (bytes[i] & 0xFF);
        }
        return new String(chars);
    }
}
