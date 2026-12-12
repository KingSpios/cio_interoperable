package com.cio.createinteroperable.thermal.steam;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.util.Mth;

/**
 * The shared valve rule for the Steam Outlet and the Steam Hearth: the shaft's
 * real rotation opens (positive speed) or closes (negative) the valve, and one
 * full turn ({@link #DEGREES_PER_FULL_SWEEP}) goes from fully closed to fully
 * open.
 *
 * <p>A Valve Handle click spins its shaft for at least 3 ticks (Create pads
 * every activation by 2 ticks, see {@code SteamOutletBlockEntity}'s valve notes),
 * about 29° at the Copper Valve Handle's 32 RPM, so the smallest click moves the
 * valve about 8%; a default 90° click about 30%; a handle set to 360° fully
 * opens or closes it in one click. Was 2880° (8 turns) on the outlet until
 * 0.1.150, which the user found far too slow.</p>
 */
public final class SteamValve {
    public static final double DEGREES_PER_FULL_SWEEP = 360.0;

    private SteamValve() {
    }

    /** The valve position after one tick of the shaft turning at {@code speed}. */
    public static float step(float current, float speed) {
        if (speed == 0) {
            return current;
        }
        double degreesThisTick = KineticBlockEntity.convertToAngular(Math.abs(speed));
        double deltaFraction = degreesThisTick / DEGREES_PER_FULL_SWEEP;
        return (float) Mth.clamp(current + Math.signum(speed) * deltaFraction, 0.0, 1.0);
    }
}
