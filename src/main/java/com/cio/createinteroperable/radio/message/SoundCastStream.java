package com.cio.createinteroperable.radio.message;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The sounds around a CIO station (a phone on a radio call), on the air as a sound station in
 * Microcast's protocol (see {@link AirMessages}): changes as they happen in
 * {@code {microcast = 1, k = "snd", st, e = entries}}, a beacon every 2 s with what is playing
 * now ({@code k = "hi"}, {@code np}) so a receiver that tunes in late joins songs and loops
 * part-way, and {@code eos = true} at the end. Entries are
 * {@code {o = op, s = sound, v, p, i = id, g = song, t = ticks in, c = category}}, arrays keyed
 * 1, 2, ... as Lua tables arrive. CIO's radios and Microcast listeners both play them.
 * One stream per broadcast; not thread-safe.
 */
public final class SoundCastStream {
    /** Ticks between beacons. */
    public static final int BEACON_TICKS = 40;
    /** Most entries one message carries. */
    private static final int MAX_ENTRIES = 24;

    private record Playing(String sound, @Nullable String category, float volume, float pitch, boolean song, long started) {
    }

    @Nullable
    private final String name;
    private final Map<Integer, Playing> playing = new LinkedHashMap<>();
    private final List<Map<String, Object>> pending = new ArrayList<>();
    private long lastBeacon = Long.MIN_VALUE / 2;
    private boolean sentAny;

    /** {@code name}: the station's name ({@code st}), or null for none. */
    public SoundCastStream(@Nullable String name) {
        this.name = name;
    }

    /** A one-off sound. */
    public void play(String sound, @Nullable String category, float volume, float pitch) {
        pending.add(entry("play", 0, sound, category, volume, pitch, false, -1));
    }

    /** A loop or song {@code id} started, {@code elapsed} ticks in (-1 when unknown). */
    public void start(int id, String sound, @Nullable String category, float volume, float pitch, boolean song,
                      long elapsed, long now) {
        playing.put(id, new Playing(sound, category, volume, pitch, song, now - Math.max(0, elapsed)));
        pending.add(entry("start", id, sound, category, volume, pitch, song, elapsed));
    }

    /** Loop {@code id}'s volume or pitch changed. */
    public void update(int id, float volume, float pitch) {
        Playing was = playing.get(id);
        if (was != null) {
            playing.put(id, new Playing(was.sound(), was.category(), volume, pitch, was.song(), was.started()));
            pending.add(entry("update", id, was.sound(), was.category(), volume, pitch, was.song(), -1));
        }
    }

    /** Loop or song {@code id} ended. */
    public void stop(int id) {
        if (playing.remove(id) != null) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("o", "stop");
            entry.put("i", (double) id);
            pending.add(entry);
        }
    }

    /** The messages ready to go on the air now: the changes since the last call, and a beacon when one is due. */
    public List<Map<String, Object>> poll(long now) {
        List<Map<String, Object>> out = new ArrayList<>(1);
        for (int from = 0; from < pending.size(); from += MAX_ENTRIES) {
            out.add(message("snd", "e", pending.subList(from, Math.min(pending.size(), from + MAX_ENTRIES))));
        }
        pending.clear();
        if (now - lastBeacon >= BEACON_TICKS && (sentAny || !out.isEmpty() || !playing.isEmpty())) {
            lastBeacon = now;
            List<Map<String, Object>> nowPlaying = new ArrayList<>(playing.size());
            playing.forEach((id, p) -> nowPlaying.add(entry("start", id, p.sound(), p.category(), p.volume(), p.pitch(),
                    p.song(), now - p.started())));
            out.add(message("hi", "np", nowPlaying));
        }
        sentAny |= !out.isEmpty();
        return out;
    }

    /** The closing message (everything stops at the receivers), or null when nothing was ever sent. */
    @Nullable
    public Map<String, Object> end() {
        if (!sentAny) {
            return null;
        }
        Map<String, Object> message = message("snd", "e", List.of());
        message.put("eos", true);
        return message;
    }

    private Map<String, Object> message(String kind, String listKey, List<Map<String, Object>> entries) {
        Map<String, Object> message = new HashMap<>();
        message.put("microcast", 1.0);
        message.put("k", kind);
        if (name != null) {
            message.put("st", name);
        }
        Map<Double, Object> list = new LinkedHashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            list.put((double) (i + 1), entries.get(i));
        }
        message.put(listKey, list);
        return message;
    }

    private static Map<String, Object> entry(String op, int id, String sound, @Nullable String category, float volume,
                                             float pitch, boolean song, long elapsed) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("o", op);
        entry.put("i", (double) id);
        entry.put("s", sound);
        entry.put("v", (double) volume);
        entry.put("p", (double) pitch);
        entry.put("g", song);
        if (elapsed >= 0) {
            entry.put("t", (double) elapsed);
        }
        if (category != null) {
            entry.put("c", category);
        }
        return entry;
    }
}
