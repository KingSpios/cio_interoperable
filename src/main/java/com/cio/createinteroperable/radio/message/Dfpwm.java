package com.cio.createinteroperable.radio.message;

/**
 * DFPWM, CC: Tweaked's 1-bit audio codec, ported line for line from its
 * {@code cc/audio/dfpwm.lua} (DFPWM1a, by GreaseMonkey), so audio a Radio Telephone
 * encodes decodes in a computer's {@code require("cc.audio.dfpwm")} exactly as the
 * computer's own would, and back. Samples are -128..127 at 48 kHz, eight to a byte, low
 * bit first. Each encoder and decoder keeps the state of one stream. The Microphone's
 * peripheral encodes with it too.
 */
public final class Dfpwm {
    private static final int PREC = 10;
    private static final int PREC_POW = 1 << PREC;
    private static final int PREC_POW_HALF = 1 << (PREC - 1);
    private static final int STRENGTH_MIN = 1 << (PREC - 8 + 1);

    private Dfpwm() {
    }

    /** The shared adaptive predictor: where the signal is heading after each bit. */
    private static final class Predictor {
        private int charge;
        private int strength;
        private boolean previousBit;

        int next(boolean bit) {
            int target = bit ? 127 : -128;
            int nextCharge = charge + Math.floorDiv(strength * (target - charge) + PREC_POW_HALF, PREC_POW);
            if (nextCharge == charge && nextCharge != target) {
                nextCharge += bit ? 1 : -1;
            }
            int z = bit == previousBit ? PREC_POW - 1 : 0;
            int nextStrength = strength;
            if (nextStrength != z) {
                nextStrength += bit == previousBit ? 1 : -1;
            }
            if (nextStrength < STRENGTH_MIN) {
                nextStrength = STRENGTH_MIN;
            }
            charge = nextCharge;
            strength = nextStrength;
            previousBit = bit;
            return charge;
        }
    }

    public static final class Encoder {
        private final Predictor predictor = new Predictor();
        private int previousCharge;

        /** {@code pcm} (-128..127, padded with 0 to a whole byte) to DFPWM. */
        public byte[] encode(int[] pcm) {
            byte[] out = new byte[(pcm.length + 7) / 8];
            for (int i = 0; i < out.length; i++) {
                int thisByte = 0;
                for (int j = 0; j < 8; j++) {
                    int index = i * 8 + j;
                    int input = index < pcm.length ? Math.max(-128, Math.min(127, pcm[index])) : 0;
                    boolean bit = input > previousCharge || (input == previousCharge && input == 127);
                    thisByte = (thisByte >> 1) | (bit ? 128 : 0);
                    previousCharge = predictor.next(bit);
                }
                out[i] = (byte) thisByte;
            }
            return out;
        }
    }

    public static final class Decoder {
        private final Predictor predictor = new Predictor();
        private int lowPassCharge;
        private int previousCharge;
        private boolean previousBit;

        /** DFPWM to samples, -128..127. */
        public int[] decode(byte[] dfpwm) {
            int[] out = new int[dfpwm.length * 8];
            int n = 0;
            for (byte b : dfpwm) {
                int inputByte = b & 0xFF;
                for (int k = 0; k < 8; k++) {
                    boolean bit = (inputByte & 1) != 0;
                    int charge = predictor.next(bit);
                    int antijerk = charge;
                    if (bit != previousBit) {
                        antijerk = Math.floorDiv(charge + previousCharge + 1, 2);
                    }
                    previousCharge = charge;
                    previousBit = bit;
                    lowPassCharge += Math.floorDiv((antijerk - lowPassCharge) * 140 + 0x80, 256);
                    out[n++] = lowPassCharge;
                    inputByte >>= 1;
                }
            }
            return out;
        }
    }
}
