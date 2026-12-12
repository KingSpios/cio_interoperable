package com.cio.createinteroperable.inverter.cee;

/**
 * Which way round Electro Energetics' solver stamps a micro-ticker's Norton current source, so
 * CIO's own {@code MicroTickingElectricalProperties} ({@link InverterDevice.PhaseSource},
 * {@link RectifierCore.PhaseLoad}) read their terminal voltage the same way the solver drives it.
 *
 * <ul>
 *   <li><b>CEE 1.1.x</b> (the {@code 1.21.1-stable-1.1.x} line, incl. 1.1.4): a source {@code J}
 *   behind {@code R}, connected {@code (n1, n2)}, gives {@code V(n2) - V(n1) = J * R} open
 *   circuit. CEE's Three-Phase Alternator Brushes read {@code V(n2) - V(n1)}.</li>
 *   <li><b>CEE 1.2.0 dev</b> (the {@code 1.21.1} line, autobuild-114 onwards, commit
 *   {@code 0b10dd3} "Improve topology optimizations"): the stamp is reversed, so
 *   {@code V(n1) - V(n2) = J * R}. CEE flipped its own alternator, accumulator, capacitor and
 *   inductor in the same commit.</li>
 * </ul>
 *
 * <p>Detected once from {@code NortonProperties}, a class that the same commit added (absent
 * from 1.1.1 and 1.1.4, present in every dev build since). The lookup is by name, so it never
 * links CEE's classes. Sources built through CEE's own builder ({@code voltageSourceWithResistance},
 * Power Kits, couplers, the rectifier's DC side) don't need this: CEE flipped those itself.</p>
 */
final class CeeSignConvention {
    static final String DEV_MARKER = "com.george_vi.electroenergetics.simulation.electrical_properties.NortonProperties";

    /**
     * True on the dev solver: a current source raises {@code n1} above {@code n2}. Not final so
     * the off-line tests can run the formulas both ways; set once at class load in game.
     */
    static boolean n1Positive = detect();

    private CeeSignConvention() {
    }

    private static boolean detect() {
        boolean dev;
        try {
            Class.forName(DEV_MARKER, false, CeeSignConvention.class.getClassLoader());
            dev = true;
        } catch (ClassNotFoundException | LinkageError e) {
            dev = false;
        }
        com.mojang.logging.LogUtils.getLogger().info("[CIO] Inverter/Rectifier micro-tickers use the {} source convention",
                dev ? "CEE 1.2 dev (n1 positive)" : "CEE 1.1 (n2 positive)");
        return dev;
    }

    /**
     * Connect a micro-ticker as {@code (first(plus, minus), second(plus, minus))} and
     * {@link #across} reads {@code V(plus) - V(minus)} on either convention, with a positive
     * current source pushing current out of {@code plus}.
     */
    static int first(int plus, int minus) {
        return n1Positive ? plus : minus;
    }

    static int second(int plus, int minus) {
        return n1Positive ? minus : plus;
    }

    /**
     * The voltage across a micro-ticker at one micro-tick, in the direction its own current source
     * drives: open circuit this equals {@code J * R}, and {@code J - across / R} is the current it
     * delivers to the circuit.
     */
    static double across(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
        double v1 = allVoltages[n1 * totalMicroTicks + microTick];
        double v2 = allVoltages[n2 * totalMicroTicks + microTick];
        return n1Positive ? v1 - v2 : v2 - v1;
    }
}
