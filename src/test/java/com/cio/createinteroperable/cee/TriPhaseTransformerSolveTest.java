package com.cio.createinteroperable.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.CircuitBuilder;
import com.george_vi.electroenergetics.simulation.WrappedIndexedNode;
import com.george_vi.electroenergetics.simulation.electrical_properties.ElectricalProperties;
import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;
import com.george_vi.electroenergetics.simulation.simulator.Network;
import com.george_vi.electroenergetics.simulation.util.CholeskySolver;
import com.george_vi.electroenergetics.simulation.util.LUSolver;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The Three-Phase Pole Transformer's windings solved by Electro Energetics' own solver, off-line
 * (the harness of {@code InverterAcSolveTest}): a 230 V-per-phase star source at 50 Hz on the
 * primary, resistors from each secondary line to the neutral. With the slider at {@code ratio}
 * the secondary must give 230 / ratio V line-to-neutral, and a single loaded phase must still
 * get its voltage (the delta primary carries an unbalanced star load).
 */
class TriPhaseTransformerSolveTest {
    private static final int MICRO_TICKS = 32;
    private static final double PHASE_RMS = 230.0;
    private static final double HZ = 50.0;

    private static double rms(double[] all, int a, int b) {
        double sum = 0;
        for (int t = 0; t < MICRO_TICKS; t++) {
            double d = all[a * MICRO_TICKS + t] - all[b * MICRO_TICKS + t];
            sum += d * d;
        }
        return Math.sqrt(sum / MICRO_TICKS);
    }

    /** A stiff sine source (Norton, 0.01 ohm), connected (phase, neutral). */
    private static final class Sine extends MicroTickingElectricalProperties {
        private final double start, step, peak;

        Sine(double start, double step, double peak) {
            this.start = start;
            this.step = step;
            this.peak = peak;
            this.resistance = 0.01;
        }

        @Override
        public void tick(double[] allVoltages, int microTick, int totalMicroTicks, int n1, int n2) {
            resistance = 0.01;
            currentSource = peak * Math.sin(Math.toRadians(start + step * microTick)) / 0.01;
        }

        @Override
        public void afterTick(double[] allVoltages, int n1, int n2, int microTick, int totalMicroTicks) {
        }
    }

    /** Returns the secondary line-to-neutral RMS voltages. */
    private double[] solve(double ratio, double[] loadOhms) {
        BlockPos source = new BlockPos(0, 0, 0), transformer = new BlockPos(3, 0, 0);
        CircuitBuilder circuit = new CircuitBuilder(new HashSet<>());
        BridgeCollector bridges = new BridgeCollector(circuit, null, MICRO_TICKS);
        InWorldNode n = new InWorldNode(6, source);
        InWorldNode[] l = {new InWorldNode(3, source), new InWorldNode(4, source), new InWorldNode(5, source)};
        double step = 360.0 * HZ / 20.0 / MICRO_TICKS;
        double[] offsets = {0, -120, -240};
        for (int i = 0; i < 3; i++) {
            circuit.connect(l[i], n, new Sine(offsets[i], step, Math.sqrt(2) * PHASE_RMS));
            circuit.connect(l[i], new InWorldNode(CeeTriPhaseTransformerDevice.L1_IN + i, transformer),
                    ElectricalProperties.resistor(0.05));
        }
        circuit.defaultZeroPotential(n, 150);

        CeeTriPhaseTransformerDevice.stamp(bridges, transformer, ratio, CeeTriPhaseTransformerDevice.newWindings());

        InWorldNode neutral = new InWorldNode(CeeTriPhaseTransformerDevice.NEUTRAL, transformer);
        BlockPos loads = new BlockPos(6, 0, 0);
        for (int i = 0; i < 3; i++) {
            if (loadOhms[i] > 0) {
                InWorldNode out = new InWorldNode(CeeTriPhaseTransformerDevice.L1_OUT + i, transformer);
                InWorldNode p = new InWorldNode(i, loads);
                circuit.connect(out, p, ElectricalProperties.resistor(0.05));
                circuit.connect(p, neutral, ElectricalProperties.resistor(loadOhms[i]));
            }
        }
        circuit.defaultZeroPotential(neutral, 100);

        List<Network> networks = new ArrayList<>();
        for (List<WrappedIndexedNode> nodes : circuit.dfsAndGround()) {
            Network network = new Network(nodes, circuit, null);
            network.optimize();
            network.mapToSimNodes();
            networks.add(network);
        }
        double[] all = new double[circuit.allNodes().size() * MICRO_TICKS];
        for (int t = 0; t < MICRO_TICKS; t++) {
            for (Long2ObjectMap.Entry<MicroTickingElectricalProperties> e : circuit.microTickers.long2ObjectEntrySet()) {
                e.getValue().tick(all, t, MICRO_TICKS, (int) (e.getLongKey() >> 32), (int) e.getLongKey());
            }
            for (Network network : networks) {
                network.formMatrix();
                double[] result = network.voltageSourcesInMatrix ? LUSolver.solve(network.conductanceMatrix, network.rhsVector)
                        : CholeskySolver.solve(network.conductanceMatrix, network.rhsVector);
                network.getResults(result, all, t, MICRO_TICKS);
            }
            for (Long2ObjectMap.Entry<MicroTickingElectricalProperties> e : circuit.microTickers.long2ObjectEntrySet()) {
                e.getValue().afterTick(all, (int) (e.getLongKey() >> 32), (int) e.getLongKey(), t, MICRO_TICKS);
            }
        }
        int nIdx = circuit.getNode(neutral).ordinal;
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            out[i] = rms(all, circuit.getNode(new InWorldNode(CeeTriPhaseTransformerDevice.L1_OUT + i, transformer)).ordinal, nIdx);
        }
        System.out.printf("ratio %.2f loads %s -> L-N out %.1f / %.1f / %.1f V%n", ratio,
                java.util.Arrays.toString(loadOhms), out[0], out[1], out[2]);
        return out;
    }

    @Test
    void oneToOneKeepsTheVoltage() {
        double[] out = solve(1.0, new double[]{50, 50, 50});
        for (double v : out) {
            assertEquals(PHASE_RMS, v, 6.0);
        }
    }

    @Test
    void ratioTwoHalvesTheVoltage() {
        double[] out = solve(2.0, new double[]{50, 50, 50});
        for (double v : out) {
            assertEquals(PHASE_RMS / 2, v, 4.0);
        }
    }

    @Test
    void oneLoadedPhaseStillGetsItsVoltage() {
        double[] out = solve(1.0, new double[]{20, 0, 0});
        assertEquals(PHASE_RMS, out[0], 8.0);
    }
}
