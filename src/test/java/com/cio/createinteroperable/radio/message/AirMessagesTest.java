package com.cio.createinteroperable.radio.message;

import com.cio.createinteroperable.radio.ContentKind;
import com.cio.createinteroperable.radio.Selectivity;
import com.cio.createinteroperable.telephone.PhoneLineFilter;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every protocol {@link AirMessages} reads, as messages arrive from Lua (numbers are doubles, arrays are maps from 1). */
class AirMessagesTest {

    @Test
    void typedAudioFromALuaString() {
        byte[] bytes = {0x55, (byte) 0xAA, 0x00, (byte) 0xFF};
        StringBuilder lua = new StringBuilder();
        for (byte b : bytes) {
            lua.append((char) (b & 0xFF));
        }
        List<AirContent> contents = AirMessages.decode(Map.of("type", "audio", "format", "DFPWM", "data", lua.toString()));
        AirContent.Audio audio = only(contents, AirContent.Audio.class);
        assertEquals(ContentKind.TYPED_AUDIO, audio.kind());
        assertArrayEquals(bytes, audio.dfpwm());
    }

    @Test
    void typedAudioInAnotherFormatIsNotPlayed() {
        assertTrue(AirMessages.decode(Map.of("type", "audio", "format", "pcm8", "data", "abc")).isEmpty());
    }

    @Test
    void teleLinkAudio() {
        byte[] bytes = {1, 2, 3, 4, 5};
        List<AirContent> contents = AirMessages.decode(Map.of("telelink", 1.0, "k", "audio",
                "a", Base64.getEncoder().encodeToString(bytes)));
        AirContent.Audio audio = only(contents, AirContent.Audio.class);
        assertEquals(ContentKind.TELELINK_AUDIO, audio.kind());
        assertArrayEquals(bytes, audio.dfpwm());
    }

    @Test
    void brokenTeleLinkAudioIsSkipped() {
        assertTrue(AirMessages.decode(Map.of("k", "audio", "a", "not base64 at all!")).isEmpty());
    }

    @Test
    void microcastSoundsInOrder() {
        Map<Object, Object> entries = new HashMap<>();
        entries.put(2.0, Map.of("o", "start", "s", "minecraft:music_disc.cat", "v", 0.9, "p", 1.0, "i", 9.0,
                "g", true, "t", 40.0, "c", "records"));
        entries.put(1.0, Map.of("o", "play", "s", "minecraft:block.note_block.harp", "v", 0.5, "i", 0.0));
        entries.put(3.0, Map.of("o", "stop", "i", 7.0));
        entries.put(4.0, Map.of("o", "start")); // no sound: skipped
        List<AirContent> contents = AirMessages.decode(Map.of("microcast", 1.0, "k", "snd", "st", "Radio CIO", "e", entries));

        assertInstanceOf(AirContent.SoundStation.class, contents.get(0));
        AirContent.Sounds sounds = only(contents, AirContent.Sounds.class);
        assertEquals(3, sounds.entries().size());
        AirContent.SoundEntry harp = sounds.entries().get(0);
        assertEquals(AirContent.Op.PLAY, harp.op());
        assertNull(harp.category());
        assertEquals(-1, harp.elapsed());
        AirContent.SoundEntry song = sounds.entries().get(1);
        assertEquals(AirContent.Op.START, song.op());
        assertEquals("minecraft:music_disc.cat", song.sound());
        assertEquals("records", song.category());
        assertTrue(song.song());
        assertEquals(40, song.elapsed());
        assertEquals(9, song.id());
        AirContent.SoundEntry stop = sounds.entries().get(2);
        assertEquals(AirContent.Op.STOP, stop.op());
        assertNull(stop.sound());
        assertEquals("Radio CIO", only(contents, AirContent.StationName.class).name());
    }

    @Test
    void microcastBeaconAndEnd() {
        Map<Object, Object> playing = Map.of(1.0, Map.of("o", "start", "s", "minecraft:music_disc.far", "i", 11.0, "g", true));
        List<AirContent> beacon = AirMessages.decode(Map.of("microcast", 1.0, "k", "hi", "np", playing));
        assertEquals(1, only(beacon, AirContent.NowPlaying.class).entries().size());

        List<AirContent> end = AirMessages.decode(Map.of("microcast", 1.0, "type", "audio", "format", "dfpwm",
                "data", "U", "eos", true));
        only(end, AirContent.EndOfBroadcast.class);
        only(end, AirContent.Audio.class);
    }

    @Test
    void stationNamesByPriority() {
        assertEquals("Tower", only(AirMessages.decode(Map.of("radiotronic", "msg", "call", "Tower", "text", "hi")),
                AirContent.StationName.class).name());
        assertEquals("Kitchen", only(AirMessages.decode(Map.of("cl", "Kitchen", "call", "Radio Telephone 555")),
                AirContent.StationName.class).name());
        assertTrue(AirMessages.decode(Map.of("call", " \u0007 ")).isEmpty(), "blank after cleaning: no name");
        assertEquals(AirMessages.MAX_NAME, AirMessages.cleanName("x".repeat(80)).length());
    }

    @Test
    void plainMessagesCarryNothing() {
        assertTrue(AirMessages.decode(Map.of("text", "hello")).isEmpty());
    }

    @Test
    void selectivity() {
        assertEquals(PhoneLineFilter.FULL, Selectivity.EXACT.quality(1200, 1200));
        assertEquals(0f, Selectivity.EXACT.quality(1200, 1201));
        assertEquals(PhoneLineFilter.FULL, Selectivity.ADJACENT.quality(1200, 1200));
        assertEquals(PhoneLineFilter.POOR, Selectivity.ADJACENT.quality(1200, 1199));
        assertEquals(PhoneLineFilter.POOR, Selectivity.ADJACENT.quality(1200, 1201));
        assertEquals(0f, Selectivity.ADJACENT.quality(1200, 1202));
    }

    private static <T extends AirContent> T only(List<AirContent> contents, Class<T> type) {
        List<T> found = contents.stream().filter(type::isInstance).map(type::cast).toList();
        assertEquals(1, found.size(), "one " + type.getSimpleName() + " in " + contents);
        return found.get(0);
    }
}
