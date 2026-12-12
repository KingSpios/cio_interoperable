package com.cio.createinteroperable.radio.message;

import com.cio.createinteroperable.radio.ContentKind;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What a message on the air carries, whatever protocol it came in ({@link AirMessages} decodes
 * them): audio, a sound station's sounds, a station's name. One message can carry several.
 */
public sealed interface AirContent {

    /** DFPWM audio at 48 kHz, of {@code kind} {@link ContentKind#TELELINK_AUDIO} or {@link ContentKind#TYPED_AUDIO}. */
    record Audio(ContentKind kind, byte[] dfpwm) implements AirContent {
    }

    /** The sender is a sound station (it has songs and loops on the air, even if none right now). */
    record SoundStation() implements AirContent {
    }

    /** Changes to the station's sounds, in order: one-offs played, loops and songs started, changed, stopped. */
    record Sounds(List<SoundEntry> entries) implements AirContent {
        public Sounds {
            entries = List.copyOf(entries);
        }
    }

    /** Everything the station has playing now (its beacon): what was missed starts, what isn't listed stops. */
    record NowPlaying(List<SoundEntry> entries) implements AirContent {
        public NowPlaying {
            entries = List.copyOf(entries);
        }
    }

    /** The station went off the air: its songs and loops stop. */
    record EndOfBroadcast() implements AirContent {
    }

    /** The station's name (a call sign, a phone's label), cleaned and short. */
    record StationName(String name) implements AirContent {
    }

    /** What happens to one of a station's sounds. */
    enum Op {
        /** A one-off sound. */
        PLAY,
        /** A loop or song starts ({@code id} names it until {@link #STOP}). */
        START,
        /** A loop's volume or pitch changed. */
        UPDATE,
        STOP
    }

    /**
     * One entry of a station's sound list, as sent: plain values, turned into the game's sound and
     * category where it is played.
     *
     * @param sound    the sound event's id ({@code "minecraft:music_disc.cat"}); null only for {@link Op#STOP}
     * @param category the sound category's name ({@code "records"}); null when not sent
     * @param elapsed  ticks a loop or song already played when it starts; -1 when unknown
     */
    record SoundEntry(Op op, int id, @Nullable String sound, @Nullable String category, float volume, float pitch,
                      boolean song, long elapsed) {
    }
}
