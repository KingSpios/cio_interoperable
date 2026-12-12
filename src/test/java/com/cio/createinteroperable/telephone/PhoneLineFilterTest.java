package com.cio.createinteroperable.telephone;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link PhoneLineFilter} does what a phone line does to a sound: keeps the telephone band,
 * coarsens it, and adds nothing (silence stays silent; no noise bed).
 */
class PhoneLineFilterTest {
    private static final float RATE = 48_000f;

    @Test
    void silenceStaysSilent() {
        short[] silence = new short[48_000];
        new PhoneLineFilter(RATE, 1).process(silence);
        for (short s : silence) {
            assertEquals(0, s);
        }
    }

    @Test
    void keepsTheTelephoneBand() {
        double voice = rms(tone(1000, 0.3));
        double rumble = rms(tone(60, 0.3));
        double hiss = rms(tone(12_000, 0.3));
        assertTrue(voice > 2000, "1 kHz should pass, rms " + voice);
        assertTrue(rumble < voice * 0.15, "60 Hz should be cut, rms " + rumble + " vs " + voice);
        assertTrue(hiss < voice * 0.15, "12 kHz should be cut, rms " + hiss + " vs " + voice);
    }

    @Test
    void coarsensTheSignal() {
        short[] out = tone(1000, 0.3);
        Set<Short> levels = new HashSet<>();
        int changes = 0;
        for (int i = 24_000; i < out.length; i++) {
            levels.add(out[i]);
            if (out[i] != out[i - 1]) {
                changes++;
            }
        }
        // 6-bit companding: at most 65 distinct levels; 8 kHz hold: at most one change per 6 samples.
        assertTrue(levels.size() <= 65, "levels " + levels.size());
        assertTrue(changes <= (out.length - 24_000) / 6 + 1, "changes " + changes);
    }

    @Test
    void poorQualityIsWorse() {
        // Half quality distorts a voice-band tone a lot more (coarser steps, slower codec clock).
        double full = signalToDistortion(tone(1000, 0.3, PhoneLineFilter.FULL), 1000);
        double poor = signalToDistortion(tone(1000, 0.3, PhoneLineFilter.POOR), 1000);
        assertTrue(poor < full / 4, "signal to distortion at half quality " + poor + " vs full " + full);
        short[] out = tone(1000, 0.3, PhoneLineFilter.POOR);
        Set<Short> levels = new HashSet<>();
        for (int i = 24_000; i < out.length; i++) {
            levels.add(out[i]);
        }
        assertTrue(levels.size() <= 17, "levels " + levels.size());
    }

    @Test
    void stereoChannelsAreFilteredApart() {
        short[] stereo = new short[96_000];
        for (int i = 0; i < 48_000; i++) {
            stereo[2 * i] = (short) (Math.sin(2 * Math.PI * 1000 * i / RATE) * 0.3 * 32767);
        }
        new PhoneLineFilter(RATE, 2).process(stereo);
        for (int i = 0; i < 48_000; i++) {
            assertEquals(0, stereo[2 * i + 1]);
        }
    }

    /** One second of a sine at {@code hz}, {@code amplitude} of full scale, filtered. */
    private static short[] tone(double hz, double amplitude) {
        return tone(hz, amplitude, PhoneLineFilter.FULL);
    }

    private static short[] tone(double hz, double amplitude, float quality) {
        short[] samples = new short[48_000];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) (Math.sin(2 * Math.PI * hz * i / RATE) * amplitude * 32767);
        }
        new PhoneLineFilter(RATE, 1, quality).process(samples);
        return samples;
    }

    /**
     * Power of the {@code hz} component over the power of everything else, in the second
     * half (the component found by projecting on a sine and a cosine, so the filters' phase
     * shift doesn't count as distortion).
     */
    private static double signalToDistortion(short[] samples, double hz) {
        int from = samples.length / 2;
        double s = 0, c = 0, total = 0;
        for (int i = from; i < samples.length; i++) {
            double w = 2 * Math.PI * hz * i / RATE;
            s += samples[i] * Math.sin(w);
            c += samples[i] * Math.cos(w);
            total += (double) samples[i] * samples[i];
        }
        int n = samples.length - from;
        double a = 2 * s / n, b = 2 * c / n;
        double signal = (a * a + b * b) / 2 * n;
        return signal / Math.max(1e-9, total - signal);
    }

    /** RMS of the second half (past the filters' settling). */
    private static double rms(short[] samples) {
        double sum = 0;
        int from = samples.length / 2;
        for (int i = from; i < samples.length; i++) {
            sum += (double) samples[i] * samples[i];
        }
        return Math.sqrt(sum / (samples.length - from));
    }
}
