package com.cio.createinteroperable.telephone;

/**
 * What a telephone line does to sound: the voice and the world sounds carried down a call
 * come out of the far phone band-limited and coarsened, like audio squeezed through a
 * low-bitrate phone codec. Nothing is added (the line's hiss is separate); the sound itself
 * loses quality:
 * <ol>
 *     <li>the telephone band only, 300 - 3400 Hz;</li>
 *     <li>squashed dynamics (a fast compressor with make-up gain), as a phone line's
 *     automatic level control does;</li>
 *     <li>resampled to 8 kHz with a sample-and-hold, whose images give the gritty top of a
 *     narrowband codec;</li>
 *     <li>&mu;-law companded down to {@link #LEVELS} levels, so the quantisation grain rides on
 *     the signal and is silent in silence.</li>
 * </ol>
 *
 * <p>A {@code quality} below 1 makes it worse still: a radio tuned a channel off the
 * transmitter ({@link #POOR}) hears a narrower band, a slower codec clock and coarser steps.
 * At 0.5: 450 - 2500 Hz, 5 kHz, 16 levels.</p>
 *
 * <p>One filter per stream: it keeps state from one block of samples to the next.
 * Interleaved 16-bit samples, any channel count, any sample rate. Not thread-safe.</p>
 */
public final class PhoneLineFilter {
    /** A phone line's quality. */
    public static final float FULL = 1f;
    /** A signal a channel off: half the quality. */
    public static final float POOR = 0.5f;

    private static final double LOW_CUT_HZ = 300.0;
    private static final double HIGH_CUT_HZ = 3400.0;
    private static final double CODEC_RATE_HZ = 8000.0;
    /** Quantisation levels after &mu;-law companding (6 bits). */
    private static final int LEVELS = 64;
    private static final double MU = 255.0;
    private static final double THRESHOLD = 0.12;
    private static final double RATIO = 4.0;
    private static final double MAKEUP = 2.2;

    private final int channels;
    private final double attack;
    private final double release;
    private final double holdStep;
    private final int levels;
    private final Biquad[] highPass;
    private final Biquad[] lowPassA;
    private final Biquad[] lowPassB;
    private final double[] envelope;
    private final double[] held;
    private double holdPhase = 1.0;

    public PhoneLineFilter(float sampleRate, int channels) {
        this(sampleRate, channels, FULL);
    }

    /** As a phone line at {@code quality} (0-1; {@link #FULL} is a phone line, {@link #POOR} half that). */
    public PhoneLineFilter(float sampleRate, int channels, float quality) {
        double loss = 1.0 - Math.max(0f, Math.min(1f, quality));
        double lowCut = LOW_CUT_HZ + 300.0 * loss;
        double highCut = HIGH_CUT_HZ - 1800.0 * loss;
        this.channels = Math.max(1, channels);
        this.attack = Math.exp(-1.0 / (0.002 * sampleRate));
        this.release = Math.exp(-1.0 / (0.08 * sampleRate));
        this.holdStep = Math.min(1.0, (CODEC_RATE_HZ - 6000.0 * loss) / sampleRate);
        this.levels = Math.max(4, (int) Math.round(LEVELS * Math.pow(2.0, -4.0 * loss)));
        highPass = new Biquad[this.channels];
        lowPassA = new Biquad[this.channels];
        lowPassB = new Biquad[this.channels];
        for (int c = 0; c < this.channels; c++) {
            highPass[c] = Biquad.highPass(sampleRate, lowCut);
            lowPassA[c] = Biquad.lowPass(sampleRate, highCut);
            lowPassB[c] = Biquad.lowPass(sampleRate, highCut);
        }
        envelope = new double[this.channels];
        held = new double[this.channels];
    }

    /** Filters {@code samples} (interleaved frames) in place. */
    public void process(short[] samples) {
        process(samples, 0, samples.length);
    }

    public void process(short[] samples, int from, int to) {
        for (int i = from; i + channels <= to; i += channels) {
            boolean sample = (holdPhase += holdStep) >= 1.0;
            if (sample) {
                holdPhase -= 1.0;
            }
            for (int c = 0; c < channels; c++) {
                samples[i + c] = next(c, samples[i + c], sample);
            }
        }
    }

    /** One sample of channel {@code c}; {@code sample} is true on the codec clock's ticks. */
    private short next(int c, short in, boolean sample) {
        double x = in / 32768.0;
        x = lowPassB[c].apply(lowPassA[c].apply(highPass[c].apply(x)));
        double level = Math.abs(x);
        envelope[c] = level > envelope[c] ? attack * envelope[c] + (1 - attack) * level
                : release * envelope[c] + (1 - release) * level;
        double gain = envelope[c] > THRESHOLD ? (THRESHOLD + (envelope[c] - THRESHOLD) / RATIO) / envelope[c] : 1.0;
        x *= gain * MAKEUP;
        if (sample) {
            held[c] = quantise(x, levels);
        }
        return (short) Math.max(-32768, Math.min(32767, Math.round(held[c] * 32767.0)));
    }

    /** &mu;-law companding to {@code levels} steps and back; soft-clips at full scale. */
    private static double quantise(double x, int levels) {
        x = Math.tanh(x);
        double compressed = Math.signum(x) * Math.log1p(MU * Math.abs(x)) / Math.log1p(MU);
        double step = 2.0 / levels;
        compressed = Math.round(compressed / step) * step;
        return Math.signum(compressed) * (Math.pow(1 + MU, Math.abs(compressed)) - 1) / MU;
    }

    /** A second-order section (RBJ cookbook, Q = 0.707). */
    private static final class Biquad {
        private final double b0, b1, b2, a1, a2;
        private double x1, x2, y1, y2;

        private Biquad(double b0, double b1, double b2, double a0, double a1, double a2) {
            this.b0 = b0 / a0;
            this.b1 = b1 / a0;
            this.b2 = b2 / a0;
            this.a1 = a1 / a0;
            this.a2 = a2 / a0;
        }

        static Biquad lowPass(double rate, double cutoff) {
            double w = 2 * Math.PI * Math.min(cutoff, rate * 0.45) / rate;
            double alpha = Math.sin(w) / (2 * Math.sqrt(0.5));
            double cos = Math.cos(w);
            return new Biquad((1 - cos) / 2, 1 - cos, (1 - cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
        }

        static Biquad highPass(double rate, double cutoff) {
            double w = 2 * Math.PI * cutoff / rate;
            double alpha = Math.sin(w) / (2 * Math.sqrt(0.5));
            double cos = Math.cos(w);
            return new Biquad((1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
        }

        double apply(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            return y;
        }
    }
}
