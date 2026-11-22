package com.cio.createinteroperable.radio.message;

import com.cio.createinteroperable.radio.ContentKind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link TypedAudioStream}: the messages a CIO station puts on the air as the addon's own audio. */
class TypedAudioStreamTest {

    private static short[] tone(int samples, int amplitude) {
        short[] out = new short[samples];
        for (int i = 0; i < samples; i++) {
            out[i] = (short) (amplitude * Math.sin(i * 2 * Math.PI * 440 / 48_000));
        }
        return out;
    }

    @Test
    void speechBecomesTypedAudioTheDecoderReads() {
        TypedAudioStream stream = new TypedAudioStream("cio-phone-test");
        List<Map<String, Object>> out = stream.push(tone(TypedAudioStream.CHUNK * 2 + 100, 12_000), 0);
        assertEquals(2, out.size(), "two full 0.2 s messages; the rest waits");
        Map<String, Object> first = out.get(0);
        assertEquals("audio", first.get("type"));
        assertEquals("dfpwm", first.get("format"));
        assertEquals("cio-phone-test", first.get("stream"));
        assertEquals(1.0, first.get("seq"));
        assertEquals(2.0, out.get(1).get("seq"));
        String data = (String) first.get("data");
        assertEquals(TypedAudioStream.CHUNK / 8, data.length(), "8 samples a byte");
        assertTrue(data.chars().allMatch(c -> c < 256), "one char 0-255 per byte, as a Lua string arrives");

        AirContent.Audio audio = assertInstanceOf(AirContent.Audio.class, AirMessages.decode(first).get(0));
        assertEquals(ContentKind.TYPED_AUDIO, audio.kind());
        assertEquals(TypedAudioStream.CHUNK / 8, audio.dfpwm().length);
    }

    @Test
    void theRestGoesOutAfterAPause() {
        TypedAudioStream stream = new TypedAudioStream("s");
        assertTrue(stream.push(tone(1000, 12_000), 0).isEmpty());
        assertTrue(stream.push(null, 5).isEmpty());
        assertEquals(1, stream.push(null, 10).size(), "flushed 10 ticks after the last message");
    }

    @Test
    void silenceIsNotSentAndAStreamThatSentNothingHasNoEnd() {
        TypedAudioStream stream = new TypedAudioStream("s");
        assertTrue(stream.push(new short[TypedAudioStream.CHUNK * 3], 0).isEmpty());
        assertNull(stream.end());
    }

    @Test
    void theEndClosesTheStream() {
        TypedAudioStream stream = new TypedAudioStream("s");
        stream.push(tone(TypedAudioStream.CHUNK, 12_000), 0);
        Map<String, Object> end = stream.end();
        assertEquals(true, end.get("eos"));
        assertEquals(2.0, end.get("seq"));
    }
}
