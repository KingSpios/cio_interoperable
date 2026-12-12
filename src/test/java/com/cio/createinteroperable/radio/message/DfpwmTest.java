package com.cio.createinteroperable.radio.message;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * {@link Dfpwm} against CC: Tweaked's own {@code cc/audio/dfpwm.lua}: the reference
 * vectors below are what the Lua codec made of the same signal (run with lupa, CC's ROM
 * from z_reference_mods), so audio a Radio Telephone sends decodes in a computer exactly
 * as the computer's own would, and back.
 */
class DfpwmTest {
    private static final int[] SIGNAL = ints(
            "-11,29,18,15,9,29,65,48,46,44,64,94,73,70,72,91,115,88,86,91,107,123,92,69," +
            "98,110,119,84,63,94,101,102,65,47,78,80,75,37,23,54,50,40,3,-6,25,16,-21,-32," +
            "-36,-5,-20,-58,-64,-63,-33,-51,-90,-89,-83,-54,-76,-112,-105,-94,-66,-90,-123,-108,-93,-91,-93,-121," +
            "-99,-81,-81,-84,-107,-77,-58,-61,-65,-82,-46,-27,-34,-37,-48,-8,9,-2,-5,-11,9,45,30,27," +
            "26,47,78,57,56,59,79,104,78,78,83,101,118,88,90,97,111,121,87,68,100,108,110,74," +
            "58,90,92,88,51,38,70,67,57,21,12,43,34,20,-13,-18,13,-2,-41,-47,-47,-17,-37,-76," +
            "-76,-71,-43,-66,-103,-97,-88,-61,-86,-121,-107,-93,-69,-96,-125,-104,-88,-89,-93,-117,-89,-71,-75,-79," +
            "-97,-62,-44,-51,-56,-67,-28,-11,-22,-25,-31,12,25,10,8,7,28,60,40,39,43,64,89,65," +
            "66,73,91,110,81,84,93,108,119,86,92,102,111,115,80,65,99,102,99,63,51,84,81,72," +
            "37,29,61,51,38,5,0,31,16,0,-29,-29,0,-20,-60,-61,-57,-29,-53,-91,-86,-78,-52,-79," +
            "-114,-102,-90,-67,-95,-126,-106,-91,-70,-99,-124,-97,-80,-85,-91,-110");
    private static final int[] LUA_ENCODED = ints(
            "254,255,255,255,157,0,0,0,1,98,156,247,255,191,119,206,9,33,132,16,80,198,121,239," +
            "255,61,247,140,16,66,8,17");
    private static final int[] LUA_DECODED = ints(
            "-1,0,1,2,3,4,5,6,8,10,12,14,16,18,20,22,24,26,28,30,32,34,36,39," +
            "42,45,48,50,52,54,56,58,60,59,58,59,61,60,53,51,49,43,37,31,25,19,13,7," +
            "1,-4,-9,-14,-19,-24,-29,-34,-39,-44,-48,-52,-56,-60,-64,-68,-66,-63,-65,-68,-71,-74,-77,-80," +
            "-83,-81,-77,-78,-80,-77,-66,-62,-64,-67,-64,-53,-42,-39,-42,-40,-31,-22,-13,-11,-9,-1,7,15," +
            "22,29,36,42,48,53,58,63,68,72,76,80,84,87,84,79,80,82,85,82,77,78,81,77," +
            "62,57,59,63,60,46,42,46,51,49,36,33,30,19,7,-4,-6,-7,-16,-25,-33,-32,-30,-37," +
            "-44,-51,-49,-46,-51,-56,-62,-60,-56,-60,-65,-70,-67,-63,-66,-70,-74,-79,-83,-87,-84,-78,-71,-65," +
            "-67,-63,-48,-43,-47,-53,-51,-37,-23,-20,-27,-26,-15,-3,8,10,10,19,28,37,36,34,40,47," +
            "54,61,67,72,77,82,87,91,95,90,83,84,86,89,85,65,58,61,66,63,58,61,66,72," +
            "69,51,46,51,48,32,16,12,10,-3,-15,-26,-27,-25,-34,-43,-52,-50,-46,-52,-59,-66,-63,-58," +
            "-63,-69,-75,-71,-66,-69,-74,-79,-75,-69,-72,-77,-73,-66,-69,-74");

    @Test
    void encodesLikeCcTweaked() {
        byte[] encoded = new Dfpwm.Encoder().encode(SIGNAL);
        int[] unsigned = new int[encoded.length];
        for (int i = 0; i < encoded.length; i++) {
            unsigned[i] = encoded[i] & 0xFF;
        }
        assertArrayEquals(LUA_ENCODED, unsigned);
    }

    @Test
    void decodesLikeCcTweaked() {
        byte[] encoded = new byte[LUA_ENCODED.length];
        for (int i = 0; i < encoded.length; i++) {
            encoded[i] = (byte) LUA_ENCODED[i];
        }
        assertArrayEquals(LUA_DECODED, new Dfpwm.Decoder().decode(encoded));
    }

    @Test
    void keepsStateAcrossChunks() {
        Dfpwm.Encoder encoder = new Dfpwm.Encoder();
        byte[] first = encoder.encode(Arrays.copyOfRange(SIGNAL, 0, 128));
        byte[] second = encoder.encode(Arrays.copyOfRange(SIGNAL, 128, SIGNAL.length));
        byte[] whole = new Dfpwm.Encoder().encode(SIGNAL);
        byte[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        assertArrayEquals(whole, joined);
    }

    private static int[] ints(String csv) {
        return Arrays.stream(csv.split(",")).mapToInt(Integer::parseInt).toArray();
    }
}
