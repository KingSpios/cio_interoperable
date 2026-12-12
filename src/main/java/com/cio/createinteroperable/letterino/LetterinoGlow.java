package com.cio.createinteroperable.letterino;

/**
 * How bright each letter is, 0..1: shared by the world renderer and the screen's preview so they
 * always agree. Pure maths on the game time.
 */
public final class LetterinoGlow {
    private LetterinoGlow() {
    }

    /** What a lit-but-quiet (blink off / wave trough) letter keeps: a dim, still-visible tube. */
    public static final float TUBE = 0.16F;

    /** Supply state of a sign. */
    public enum Power {
        OFF, BROWN, ON, OVER;

        public boolean lit() {
            return this == BROWN || this == ON;
        }
    }

    /**
     * @param power the sign's supply state
     * @param mode  steady / blink / wave
     * @param slot  the letter's position in the row
     * @param phase animation phase in ticks: runs at the sign's speed while it is powered and stands still
     *              without power (blink and wave follow it)
     * @param time  real game time in ticks (the brownout flicker follows it)
     */
    public static float brightness(Power power, LetterinoSettings.Mode mode, int slot, double phase, double time) {
        if (!power.lit()) {
            return 0F;
        }
        float base = switch (mode) {
            case STEADY -> 1F;
            case BLINK -> Math.floorMod((long) (phase / 20.0), 2L) == 0 ? 1F : TUBE;
            case WAVE -> {
                double angle = phase * 0.18 - slot * 0.7;
                float w = (float) (0.5 + 0.5 * Math.sin(angle));
                yield TUBE + (1F - TUBE) * w * w;
            }
        };
        if (power == Power.BROWN) {
            return base * brown(slot, time);
        }
        return base;
    }

    /** A brownout: reduced brightness (about 30-60 %) wandering slowly per letter, with the odd deep dip. */
    static float brown(int slot, double time) {
        double a = Math.sin(time * 0.045 + slot * 12.9898);
        double b = Math.sin(time * 0.11 + slot * 78.233 + a * 2.0);
        float level = (float) (0.45 + 0.15 * (0.5 * a + 0.5 * b));
        double dip = Math.sin(time * 0.017 + slot * 37.719);
        if (dip > 0.93) {
            level *= 0.4F;
        }
        return level;
    }
}
