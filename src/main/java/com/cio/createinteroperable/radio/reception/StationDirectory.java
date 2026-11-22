package com.cio.createinteroperable.radio.reception;

import com.cio.createinteroperable.radio.message.AirContent;
import com.cio.createinteroperable.telephone.TelephoneSoundRelay;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What CIO remembers about each station on the air (by its computer): its name, and for a sound
 * station the songs and loops it has playing, kept whether or not anyone listens, so a radio
 * switched on or tuned in later joins them part-way. Forgotten when the station goes quiet.
 * Server thread; one per server, owned by {@link RadioReception}.
 */
final class StationDirectory {
    /** A sound station not heard for this long is forgotten, with the sounds it had on the air. */
    private static final int CAST_TTL_TICKS = 240;
    /** A station's name is forgotten after this long unheard. */
    private static final int NAME_TTL_TICKS = 6000;
    /** Most songs and loops one station is remembered playing. */
    private static final int MAX_CAST_SOUNDS = 32;

    private record Key(ResourceKey<Level> dimension, int sender) {
    }

    private record Named(String name, long tick) {
    }

    private static final class Cast {
        final Map<Integer, TelephoneSoundRelay.CastSound> playing = new LinkedHashMap<>();
        long heard;
    }

    /**
     * What a message changed about its station: {@code playing} = a sound station's songs and
     * loops now (null for a station that isn't one), {@code once} = one-off sounds to play now,
     * {@code name} = the station's name as last heard (null for none).
     */
    record Update(@Nullable Collection<TelephoneSoundRelay.CastSound> playing, List<AirContent.SoundEntry> once,
                  @Nullable String name) {
    }

    private final Map<Key, Cast> casts = new HashMap<>();
    private final Map<Key, Named> names = new HashMap<>();

    /**
     * Applies what {@code sender} put on the air. {@code fresh} is false for a copy of a
     * transmission already applied (a repeater's): it changes nothing but when the station was
     * last heard.
     */
    Update apply(ResourceKey<Level> dimension, int sender, List<AirContent> contents, boolean fresh, long now) {
        Key key = new Key(dimension, sender);
        Cast cast = casts.get(key);
        List<AirContent.SoundEntry> once = new ArrayList<>();
        boolean soundStation = false;
        boolean ended = false;
        for (AirContent content : contents) {
            switch (content) {
                case AirContent.StationName name -> names.put(key, new Named(name.name(), now));
                case AirContent.SoundStation station -> soundStation = true;
                case AirContent.EndOfBroadcast end -> ended = true;
                default -> {
                }
            }
        }
        if (soundStation && fresh) {
            if (cast == null) {
                cast = new Cast();
                casts.put(key, cast);
            }
            for (AirContent content : contents) {
                if (content instanceof AirContent.Sounds sounds) {
                    once.addAll(applySounds(cast, sounds.entries(), now));
                } else if (content instanceof AirContent.NowPlaying beacon) {
                    nowPlaying(cast, beacon.entries(), now);
                }
            }
        }
        if (cast != null) {
            cast.heard = now;
            if (ended) {
                cast.playing.clear(); // off the air: its songs and loops stop everywhere
            }
        }
        Named named = names.get(key);
        return new Update(cast == null ? null : List.copyOf(cast.playing.values()), once, named == null ? null : named.name());
    }

    /** Forgets stations not heard for a while. */
    void cleanup(long now) {
        casts.values().removeIf(cast -> now - cast.heard > CAST_TTL_TICKS);
        names.values().removeIf(named -> now - named.tick() > NAME_TTL_TICKS);
    }

    /** The beacon says what is playing now: start what was missed, drop what ended unheard, keep the time of what goes on. */
    private static void nowPlaying(Cast cast, List<AirContent.SoundEntry> entries, long now) {
        Map<Integer, TelephoneSoundRelay.CastSound> before = new HashMap<>(cast.playing);
        cast.playing.clear();
        applySounds(cast, entries, now);
        cast.playing.replaceAll((id, sound) -> {
            TelephoneSoundRelay.CastSound old = before.get(id);
            return old != null && old.sound().equals(sound.sound()) ? new TelephoneSoundRelay.CastSound(id, sound.sound(),
                    sound.source(), sound.volume(), sound.pitch(), sound.song(), old.startTick()) : sound;
        });
    }

    /** Brings the station's songs and loops up to date; returns its one-offs. */
    private static List<AirContent.SoundEntry> applySounds(Cast cast, List<AirContent.SoundEntry> entries, long now) {
        List<AirContent.SoundEntry> once = new ArrayList<>();
        for (AirContent.SoundEntry entry : entries) {
            switch (entry.op()) {
                case STOP -> cast.playing.remove(entry.id());
                case PLAY -> once.add(entry);
                case START, UPDATE -> {
                    ResourceLocation sound = sound(entry);
                    if (sound == null) {
                        continue;
                    }
                    TelephoneSoundRelay.CastSound before = cast.playing.get(entry.id());
                    long start;
                    if (before != null && before.sound().equals(sound) && entry.op() == AirContent.Op.UPDATE) {
                        start = before.startTick();
                    } else if (entry.elapsed() >= 0) {
                        start = now - entry.elapsed();
                    } else {
                        start = entry.song() ? now : TelephoneSoundRelay.UNKNOWN_START;
                    }
                    if (before != null || cast.playing.size() < MAX_CAST_SOUNDS) {
                        cast.playing.put(entry.id(), new TelephoneSoundRelay.CastSound(entry.id(), sound, source(entry),
                                entry.volume(), entry.pitch(), entry.song(), start));
                    }
                }
            }
        }
        return once;
    }

    /** The entry's sound event; null when its id isn't one. */
    @Nullable
    static ResourceLocation sound(AirContent.SoundEntry entry) {
        return entry.sound() == null ? null : ResourceLocation.tryParse(entry.sound());
    }

    /** The entry's sound category: as sent, else records for a song and blocks for the rest. */
    static SoundSource source(AirContent.SoundEntry entry) {
        if (entry.category() != null) {
            for (SoundSource source : SoundSource.values()) {
                if (source.getName().equalsIgnoreCase(entry.category())) {
                    return source;
                }
            }
        }
        return entry.song() ? SoundSource.RECORDS : SoundSource.BLOCKS;
    }
}
