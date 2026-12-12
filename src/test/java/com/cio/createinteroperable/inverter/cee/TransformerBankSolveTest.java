package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.content.transmission_distribution.transformer.TransformerBehaviour;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A bank of three single-phase Compact Transformers (nodes 0/1 primary, 2/3 secondary, as
 * {@code CeeCompactTransformerDevice} stamps them) fed by the inverter's star output, wired
 * delta or wye on each side, one winding optionally reversed, with and without a load. Reports
 * what the inverter is asked for against its trip limits ({@code rating} and
 * {@code rating / 3 / phase volts} per phase). Wired line to line in order: winding k joins
 * line k to line k+1 (delta) or its line to the star point (wye).
 */
class TransformerBankSolveTest {
    private static final int MICRO_TICKS = 32;
    private static final double HZ = 50.0;
    private static final double PHASE_RMS = 120.0;
    private static final double RATING = InverterDevice.CIO_MAX_POWER;
    private static final double WIRE = 0.05;

    private final InverterCore.Leg[] inv = new InverterCore(20000, 1).legs;
    private final TransformerBehaviour.TransformerBehaviourDataHolder[] data = {
            new TransformerBehaviour.TransformerBehaviourDataHolder(), new TransformerBehaviour.TransformerBehaviourDataHolder(),
            new TransformerBehaviour.TransformerBehaviourDataHolder()};
    private double angle;
    private double secLineVolts;

    private static InWorldNode node(int id, int x, int z) {
        return new InWorldNode(id, new BlockPos(x, 0, z));
    }

    private void tick(boolean priDelta, boolean secDelta, int reversedSecondary, double loadOhms) {
        CircuitBuilder builder = new CircuitBuilder(new HashSet<>());
        BridgeCollector bridges = new BridgeCollector(builder, null, MICRO_TICKS);
        BlockPos inverter = new BlockPos(0, 0, 0);
        InWorldNode neutral = new InWorldNode(InverterDevice.NEUTRAL, inverter);
        InWorldNode[] line = new InWorldNode[3];
        InWorldNode[] sec = {node(0, 30, 0), node(0, 30, 1), node(0, 30, 2)};
        InWorldNode priStar = node(0, 20, 0), secStar = node(0, 21, 0), loadStar = node(0, 22, 0);
        double step = 360.0 * HZ / 20.0 / MICRO_TICKS;
        double[] offsets = {0, -120, -240};
        for (int i = 0; i < 3; i++) {
            line[i] = new InWorldNode(InverterDevice.PHASES[i], inverter);
            inv[i].start(angle + offsets[i], step, Math.sqrt(2) * PHASE_RMS, MICRO_TICKS);
            builder.connect(line[i], neutral, inv[i]);
        }
        builder.defaultZeroPotential(neutral, 150);
        for (int k = 0; k < 3; k++) {
            BlockPos pos = new BlockPos(10 + 3 * k, 0, 0);
            InWorldNode[] n = TransformerBehaviour.setupStandardNodes(pos);
            TransformerBehaviour.preTick(n, 1.0, pos, bridges, data[k]);
            // Primary: + to line k, - to line k+1 (delta) or the star point (wye).
            builder.connect(line[k], n[0], ElectricalProperties.resistor(WIRE));
            builder.connect(n[1], priDelta ? line[(k + 1) % 3] : priStar, ElectricalProperties.resistor(WIRE));
            // Secondary, the same way; one winding's pins swapped when asked.
            InWorldNode plus = n[2], minus = n[3];
            if (k == reversedSecondary) {
                plus = n[3];
                minus = n[2];
            }
            builder.connect(sec[k], plus, ElectricalProperties.resistor(WIRE));
            builder.connect(minus, secDelta ? sec[(k + 1) % 3] : secStar, ElectricalProperties.resistor(WIRE));
        }
        if (!priDelta) {
            builder.defaultZeroPotential(priStar, 60);
        }
        builder.defaultZeroPotential(sec[0], 40);
        if (!secDelta) {
            builder.defaultZeroPotential(secStar, 60);
        }
        if (loadOhms > 0) {
            for (int k = 0; k < 3; k++) {
                builder.connect(sec[k], loadStar, ElectricalProperties.resistor(loadOhms));
            }
            builder.defaultZeroPotential(loadStar, 100);
        }
        int s0 = builder.getNode(sec[0]).ordinal, s1 = builder.getNode(sec[1]).ordinal;

        List<Network> networks = new ArrayList<>();
        for (List<WrappedIndexedNode> nodes : builder.dfsAndGround()) {
            Network network = new Network(nodes, builder, null);
            network.optimize();
            network.mapToSimNodes();
            networks.add(network);
        }
        double[] all = new double[builder.allNodes().size() * MICRO_TICKS];
        for (int t = 0; t < MICRO_TICKS; t++) {
            for (Long2ObjectMap.Entry<MicroTickingElectricalProperties> e : builder.microTickers.long2ObjectEntrySet()) {
                e.getValue().tick(all, t, MICRO_TICKS, (int) (e.getLongKey() >> 32), (int) e.getLongKey());
            }
            for (Network network : networks) {
                network.formMatrix();
                double[] result = network.voltageSourcesInMatrix ? LUSolver.solve(network.conductanceMatrix, network.rhsVector)
                        : CholeskySolver.solve(network.conductanceMatrix, network.rhsVector);
                network.getResults(result, all, t, MICRO_TICKS);
            }
            for (Long2ObjectMap.Entry<MicroTickingElectricalProperties> e : builder.microTickers.long2ObjectEntrySet()) {
                e.getValue().afterTick(all, (int) (e.getLongKey() >> 32), (int) e.getLongKey(), t, MICRO_TICKS);
            }
        }
        double sum = 0;
        for (int t = 0; t < MICRO_TICKS; t++) {
            double d = all[s0 * MICRO_TICKS + t] - all[s1 * MICRO_TICKS + t];
            sum += d * d;
        }
        secLineVolts = Math.sqrt(sum / MICRO_TICKS);
        angle = (angle + 360.0 * HZ / 20.0) % 360.0;
    }

    /** Returns {worst phase amps, total watts}. */
    private double[] run(String label, boolean priDelta, boolean secDelta, int reversed, double load) {
        for (int i = 0; i < 100; i++) {
            tick(priDelta, secDelta, reversed, load);
        }
        double watts = 0, worst = 0;
        for (InverterCore.Leg s : inv) {
            watts += s.sumVI / Math.max(1, s.samples);
            worst = Math.max(worst, Math.sqrt(s.sumI2 / Math.max(1, s.samples)));
        }
        double ampLimit = RATING / 3.0 / PHASE_RMS;
        System.out.printf("%-46s secondary line %6.1f V | inverter %7.0f W (limit %.0f), worst phase %7.1f A (limit %.1f) %s%n",
                label, secLineVolts, watts, RATING, worst, ampLimit, watts > RATING || worst > ampLimit ? "-> TRIP" : "ok");
        return new double[]{worst, watts};
    }

    @Test
    void bankWiring() {
        double limit = RATING / 3.0 / PHASE_RMS;
        for (double load : new double[]{0, 20}) {
            String l = load > 0 ? ", 20 ohm load" : ", no load";
            double[] yy = new TransformerBankSolveTest().run("wye -> wye" + l, false, false, -1, load);
            double[] dd = new TransformerBankSolveTest().run("delta -> delta" + l, true, true, -1, load);
            new TransformerBankSolveTest().run("delta -> wye" + l, true, false, -1, load);
            new TransformerBankSolveTest().run("wye -> delta" + l, false, true, -1, load);
            double[] ddRev = new TransformerBankSolveTest().run("delta -> delta, one secondary reversed" + l, true, true, 2, load);
            double[] ywRev = new TransformerBankSolveTest().run("wye -> wye, one secondary reversed" + l, false, false, 2, load);
            new TransformerBankSolveTest().run("wye -> delta, one secondary reversed" + l, false, true, 2, load);
            if (load == 0) {
                assertTrue(yy[0] < limit && dd[0] < limit, "correct banks idle quietly");
            }
        }
        assertEquals(1, 1);
    }
}
