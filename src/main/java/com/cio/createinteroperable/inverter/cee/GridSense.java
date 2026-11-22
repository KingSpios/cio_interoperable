package com.cio.createinteroperable.inverter.cee;

/**
 * What a grid on the inverter's three phase pins looks like, read from one game tick of CEE's
 * micro-tick samples (each phase's volts to the inverter's star point, in {@link InverterDevice.PhaseSource}'s
 * own sign convention).
 *
 * <p>The three samples are folded into one rotating space vector (Clarke transform):
 * {@code alpha = (2a - b - c) / 3}, {@code beta = (b - c) / sqrt(3)}. That drops anything common
 * to all three phases (a floating or offset star point), its length is the phase peak and it
 * turns once per cycle: forwards for an ABC grid, backwards for ACB. A straight-line fit of its
 * unwrapped angle over the tick gives the frequency, the sequence and where L1's sine will be at
 * the start of the next tick, so the inverter can put its own current exactly in phase.</p>
 *
 * <p>For {@code a = sin t, b = sin(t - 120), c = sin(t - 240)} the vector's angle is {@code t - 90};
 * for ACB ({@code b = sin(t + 120)}) it is {@code 90 - t}. Hence L1's angle = {@code s * psi + 90}
 * with {@code s} the direction it turns.</p>
 */
final class GridSense {
    /** Below this many volts per phase there is no grid. */
    static final double MIN_GRID_VOLTS = 5.0;
    /** A steady sine fits a straight line to within this many degrees (RMS)... */
    private static final double MAX_ANGLE_RESIDUAL = 15.0;
    /** ...and keeps its length to within this fraction (RMS / mean). */
    private static final double MAX_LENGTH_SPREAD = 0.3;
    /** Slower than this is DC, not AC. */
    private static final double MIN_STEADY_HZ = 0.5;
    private static final int MIN_SAMPLES = 6;

    private GridSense() {
    }

    /**
     * One tick's reading.
     *
     * @param rms       phase-to-star RMS volts
     * @param hz        frequency
     * @param reversed  ACB sequence (L3 follows L1)
     * @param nextAngle L1's sine angle, degrees, at the first micro-tick of the next game tick
     * @param stepDeg   how far that angle moves per micro-tick
     * @param steady    a clean, rotating three-phase supply (not DC, noise or a single phase)
     */
    record Reading(double rms, double hz, boolean reversed, double nextAngle, double stepDeg, boolean steady) {
        static final Reading NONE = new Reading(0, 0, false, 0, 0, false);

        boolean present() {
            return rms >= MIN_GRID_VOLTS;
        }
    }

    static Reading analyse(double[] a, double[] b, double[] c, int n, int microTicks) {
        if (n <= 0) {
            return Reading.NONE;
        }
        double[] psi = new double[n];
        double lengthSum = 0, lengthSq = 0;
        double previous = 0, unwrapped = 0;
        for (int m = 0; m < n; m++) {
            double alpha = (2 * a[m] - b[m] - c[m]) / 3.0;
            double beta = (b[m] - c[m]) / Math.sqrt(3);
            double length = Math.sqrt(alpha * alpha + beta * beta);
            lengthSum += length;
            lengthSq += length * length;
            double angle = Math.toDegrees(Math.atan2(beta, alpha));
            if (m == 0) {
                unwrapped = angle;
            } else {
                double d = angle - previous;
                d -= 360.0 * Math.floor((d + 180.0) / 360.0);
                unwrapped += d;
            }
            previous = angle;
            psi[m] = unwrapped;
        }
        double meanLength = lengthSum / n;
        double rms = meanLength / Math.sqrt(2);
        if (n < MIN_SAMPLES || meanLength <= 0) {
            return new Reading(rms, 0, false, 0, 0, false);
        }
        // Least squares psi = intercept + slope * m.
        double mMean = (n - 1) / 2.0, pMean = 0;
        for (double p : psi) {
            pMean += p;
        }
        pMean /= n;
        double sxy = 0, sxx = 0;
        for (int m = 0; m < n; m++) {
            sxy += (m - mMean) * (psi[m] - pMean);
            sxx += (m - mMean) * (m - mMean);
        }
        double slope = sxy / sxx;
        double intercept = pMean - slope * mMean;
        double residual = 0;
        for (int m = 0; m < n; m++) {
            double e = psi[m] - (intercept + slope * m);
            residual += e * e;
        }
        residual = Math.sqrt(residual / n);
        double spread = Math.sqrt(Math.max(0, lengthSq / n - meanLength * meanLength)) / meanLength;

        int s = slope >= 0 ? 1 : -1;
        double hz = Math.abs(slope) * microTicks * 20.0 / 360.0;
        double next = s * (intercept + slope * n) + 90.0;
        next -= 360.0 * Math.floor(next / 360.0);
        boolean steady = residual <= MAX_ANGLE_RESIDUAL && spread <= MAX_LENGTH_SPREAD && hz >= MIN_STEADY_HZ;
        return new Reading(rms, hz, s < 0, next, Math.abs(slope), steady);
    }
}
