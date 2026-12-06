package com.cio.createinteroperable.thermal.aircon;

/**
 * Client-side fan angle of an Aircon Motor. The renderer advances it by the time elapsed since it last asked, so it
 * needs no tick of its own and works the same for the Power Grid and Electro Energetics block entities.
 */
public final class AirconBladeSpin {
    /** Degrees per tick at full performance — purely cosmetic, same pace the old top-half fan used. */
    private static final float MAX_DEGREES_PER_TICK = 42f;
    /** A longer gap than this (a chunk reload, a paused renderer) is not integrated, or the fan would jump. */
    private static final float MAX_STEP_TICKS = 5f;

    private float angle;
    private float lastTime = Float.NaN;

    /**
     * @param performance the motor's smoothed 0..1 performance
     * @param time        game time in ticks including the partial tick
     * @return the fan angle in degrees, 0..360
     */
    public float advance(float performance, float time) {
        if (!Float.isNaN(lastTime)) {
            float step = Math.min(Math.max(time - lastTime, 0f), MAX_STEP_TICKS);
            angle = (angle + MAX_DEGREES_PER_TICK * performance * step) % 360f;
        }
        lastTime = time;
        return angle;
    }
}
