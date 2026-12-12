package com.cio.createinteroperable.radio.message;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link SoundCastStream}: the sounds around a phone, as a sound station our own decoder (and Microcast) reads. */
class SoundCastStreamTest {

    private static List<AirContent> decode(Map<String, Object> message) {
        return AirMessages.decode(message);
    }

    private static <T extends AirContent> T find(List<AirContent> contents, Class<T> type) {
        return contents.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    @Test
    void changesGoOutInOrderAndDecode() {
        SoundCastStream stream = new SoundCastStream("Kitchen phone");
        stream.play("minecraft:block.note_block.harp", "records", 0.5f, 1f);
        stream.start(7, "minecraft:music_disc.cat", "records", 0.9f, 1f, true, 40, 100);
        stream.update(7, 0.4f, 1f);
        stream.stop(7);
        stream.stop(99); // never started: nothing to say
        List<Map<String, Object>> out = stream.poll(100);
        assertEquals(2, out.size(), "the changes, and the first beacon");

        List<AirContent> snd = decode(out.get(0));
        assertInstanceOf(AirContent.SoundStation.class, snd.get(0));
        assertEquals("Kitchen phone", find(snd, AirContent.StationName.class).name());
        List<AirContent.SoundEntry> entries = find(snd, AirContent.Sounds.class).entries();
        assertEquals(List.of(AirContent.Op.PLAY, AirContent.Op.START, AirContent.Op.UPDATE, AirContent.Op.STOP),
                entries.stream().map(AirContent.SoundEntry::op).toList());
        AirContent.SoundEntry song = entries.get(1);
        assertEquals("minecraft:music_disc.cat", song.sound());
        assertEquals(40, song.elapsed());
        assertEquals(7, song.id());
        assertTrue(song.song());
        assertEquals("records", song.category());
    }

    @Test
    void beaconsSayWhatPlaysNowFurtherIn() {
        SoundCastStream stream = new SoundCastStream(null);
        stream.start(3, "minecraft:music_disc.far", "records", 1f, 1f, true, 10, 0);
        stream.poll(0);
        assertTrue(stream.poll(20).isEmpty(), "no beacon before 2 s, no changes");
        List<Map<String, Object>> later = stream.poll(SoundCastStream.BEACON_TICKS);
        AirContent.NowPlaying beacon = find(decode(later.get(0)), AirContent.NowPlaying.class);
        assertEquals(1, beacon.entries().size());
        assertEquals(10 + SoundCastStream.BEACON_TICKS, beacon.entries().get(0).elapsed());
    }

    @Test
    void manyChangesAreSplit() {
        SoundCastStream stream = new SoundCastStream(null);
        for (int i = 0; i < 30; i++) {
            stream.play("minecraft:entity.cow.ambient", null, 1f, 1f);
        }
        List<Map<String, Object>> out = stream.poll(0);
        assertEquals(3, out.size(), "24 + 6 entries, then a beacon");
    }

    @Test
    void theEndStopsEverythingAndQuietStreamsSayNothing() {
        assertNull(new SoundCastStream(null).end());
        SoundCastStream stream = new SoundCastStream(null);
        stream.start(1, "minecraft:block.beacon.ambient", null, 1f, 1f, false, -1, 0);
        stream.poll(0);
        find(decode(stream.end()), AirContent.EndOfBroadcast.class);
    }
}
