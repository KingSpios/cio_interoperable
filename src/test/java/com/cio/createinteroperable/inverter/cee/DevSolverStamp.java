package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.simulation.electrical_properties.ElectricalProperties;
import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;

/**
 * Runs a micro-ticker on CEE 1.1's solver (the one the tests link against) the way CEE 1.2 dev
 * stamps it. Dev puts a source's current on the right-hand side as {@code rhs[n1] += J,
 * rhs[n2] -= J}; 1.1 does {@code rhs[n1] -= J, rhs[n2] += J}. The conductance stamp is the same
 * in both, so a 1.1 stamp of {@code -J} is exactly the dev stamp of {@code J}. The wrapped
 * source's own {@code tick} / {@code afterTick} run unchanged, with the original node order, as
 * dev's dissolved / parallel wrappers call them.
 */
final class DevSolverStamp extends MicroTickingElectricalProperties {
    private final MicroTickingElectricalProperties inner;

    private DevSolverStamp(MicroTickingElectricalProperties inner) {
        this.inner = inner;
    }

    /** {@code inner} as the dev solver would see it when {@code dev}, else unchanged. */
    static ElectricalProperties of(MicroTickingElectricalProperties inner, boolean dev) {
        return dev ? new DevSolverStamp(inner) : inner;
    }

    @Override
    public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
        inner.tick(allVoltages, microTick, totalMicroTicks, n1, n2);
        resistance = inner.resistance;
        currentSource = -inner.currentSource;
    }

    @Override
    public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
        inner.afterTick(allVoltages, n1, n2, microTick, totalMicroTicks);
    }
}
