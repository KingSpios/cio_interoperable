package com.cio.createinteroperable.thermal.thermostat;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;

/**
 * The Thermostat's dial and geometry, shared by the block, its renderer, its screen and its knob.
 *
 * <h3>The dial</h3>
 * Straight up is a comfortable 20 C; every 20 C is a quarter turn: west (left, in the model) 0 C, east 40 C, almost
 * straight down -20 C on the left and 60 C on the right. A pointer stops just short of straight down
 * ({@link #STOP_DEG}) and trembles there when the temperature is past the scale's end.
 *
 * <h3>Geometry</h3>
 * The artist's model faces south (back plate on the north side of the cell, front toward +z); {@link #angleFor}
 * turns it to FACING the way the blockstate does. Model pixels, south-facing.
 */
public final class ThermostatDial {
    /** Degrees of pointer travel per degree C (a quarter turn per 20 C). */
    public static final float DEG_PER_C = 4.5f;
    public static final float CENTRE_C = 20f;
    /** The pointer's end stops, degrees from straight up. */
    public static final float STOP_DEG = 170f;
    /** The scale's ends, C. */
    public static final float MIN_C = CENTRE_C - STOP_DEG / DEG_PER_C, MAX_C = CENTRE_C + STOP_DEG / DEG_PER_C;
    /** Range of the set temperature, C. */
    public static final float MIN_SET_C = -20f, MAX_SET_C = 60f;

    /** Pivot of both gauges (model px). */
    public static final float PIVOT_X = 8f, PIVOT_Y = 8.5f;
    /** The knob's centre (model px): lowered from y 4 to y 3 with the artist's 0.1.264 model. */
    public static final float KNOB_X = 8f, KNOB_Y = 3f;

    /** Click boxes (model px, south-facing): the body, the knob, the data pin. */
    public static final double[] BODY = {5, 4, 0, 11, 12, 1.1};
    public static final double[] KNOB = {7.2, 2.2, 0, 8.8, 3.8, 1.8};
    public static final double[] PIN = {7, 2, 0, 9, 4, 1};
    /** Where the data pin's CEE node sits (model px, its front face). */
    public static final Vec3 PIN_NODE = new Vec3(8.0 / 16, 3.0 / 16, 1.0 / 16);

    private ThermostatDial() {
    }

    /**
     * The pointer's angle for {@code tempC}, in degrees, positive = toward the model's west (left as you face it),
     * with a tremble past the scale's ends ({@code timeTicks} drives it; pass 0 for a still pointer).
     */
    public static float pointerDegrees(float tempC, float timeTicks) {
        if (Float.isNaN(tempC)) {
            return 0f;
        }
        float raw = (CENTRE_C - tempC) * DEG_PER_C;
        if (raw > STOP_DEG) {
            return STOP_DEG + Mth.sin(timeTicks * 2.3f) * 1.5f - 0.75f;
        }
        if (raw < -STOP_DEG) {
            return -STOP_DEG + Mth.sin(timeTicks * 2.3f) * 1.5f + 0.75f;
        }
        return raw;
    }

    /** The blockstate's y rotation for FACING (the model faces south). */
    public static int angleFor(Direction facing) {
        return switch (facing) {
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> 0;
        };
    }

    /** A model point (block units, south-facing) turned to {@code facing}, as the blockstate turns the model. */
    public static Vec3 orient(Direction facing, Vec3 point) {
        double x = point.x, z = point.z;
        for (int i = angleFor(facing) / 90; i > 0; i--) {
            double nx = 1 - z;
            z = x;
            x = nx;
        }
        return new Vec3(x, point.y, z);
    }

    /** Whether {@code local} (block units, relative to the block) lies in {@code box} (model px) turned to {@code facing}. */
    public static boolean hits(double[] box, Direction facing, Vec3 local) {
        Vec3 a = orient(facing, new Vec3(box[0] / 16, box[1] / 16, box[2] / 16));
        Vec3 b = orient(facing, new Vec3(box[3] / 16, box[4] / 16, box[5] / 16));
        double e = 1.0e-3;
        return local.x >= Math.min(a.x, b.x) - e && local.x <= Math.max(a.x, b.x) + e
                && local.y >= a.y - e && local.y <= b.y + e
                && local.z >= Math.min(a.z, b.z) - e && local.z <= Math.max(a.z, b.z) + e;
    }

    /** A temperature in the chosen scale: one decimal, with its unit. */
    public static String format(float celsius, boolean fahrenheit) {
        if (Float.isNaN(celsius)) {
            return "--";
        }
        return AirconMotorUnit.formatTemp(celsius, fahrenheit, true);
    }
}
