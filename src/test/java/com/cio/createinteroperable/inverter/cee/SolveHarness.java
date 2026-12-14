package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.CircuitBuilder;
import com.george_vi.electroenergetics.simulation.WrappedIndexedNode;
import com.george_vi.electroenergetics.simulation.electrical_properties.ElectricalProperties;
import com.george_vi.electroenergetics.simulation.electrical_properties.MicroTickingElectricalProperties;
import com.george_vi.electroenergetics.simulation.simulator.Network;
import com.george_vi.electroenergetics.simulation.util.CholeskySolver;
import com.george_vi.electroenergetics.simulation.util.LUSolver;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * One game tick of Electro Energetics' own solver, off-line, the loop {@code SimulationTicker}
 * runs (tick every micro-ticker, solve each network, afterTick). With {@code dev} the micro-tickers
 * are stamped the CEE 1.2 dev way ({@link DevSolverStamp}) and {@link CeeSignConvention} reads that
 * way; plain sources (batteries, resistors) keep their meaning, as CEE's own builder does on dev.
 */
final class SolveHarness {
    static final int MICRO_TICKS = 32;
    /** Wire resistance between a device's pins and another block's, ohms. */
    static final double WIRE = 0.001;

    final CircuitBuilder builder = new CircuitBuilder(new HashSet<>());
    final boolean dev;
    /** Fresh positions for blocks that have their own nodes (batteries, loads). */
    private int nextBlock = 1000;

    SolveHarness(boolean dev) {
        this.dev = dev;
        CeeSignConvention.n1Positive = dev;
    }

    static InWorldNode node(int id, int x) {
        return new InWorldNode(id, new BlockPos(x, 0, 0));
    }

    /** A micro-ticker connected so {@link CeeSignConvention#across} reads {@code V(plus) - V(minus)}. */
    void forward(InWorldNode plus, InWorldNode minus, MicroTickingElectricalProperties p) {
        ElectricalProperties stamped = DevSolverStamp.of(p, dev);
        if (CeeSignConvention.n1Positive) {
            builder.connect(plus, minus, stamped);
        } else {
            builder.connect(minus, plus, stamped);
        }
    }

    void resistor(InWorldNode a, InWorldNode b, double ohms) {
        builder.connect(a, b, ElectricalProperties.resistor(ohms));
    }

    /**
     * A load of {@code ohms} on its own block, wired to {@code a} and {@code b}. CEE keeps one element
     * per node pair (a second {@code connect} between the same two nodes replaces the first), so a
     * load or source is never put straight across a device's own pins: in game it is another block,
     * joined by wires.
     */
    void load(InWorldNode a, InWorldNode b, double ohms) {
        int x = nextBlock++;
        InWorldNode p = node(0, x), q = node(1, x);
        resistor(a, p, WIRE);
        builder.connect(p, q, ElectricalProperties.resistor(ohms));
        resistor(q, b, WIRE);
    }

    /** A DC source of {@code volts} behind {@code ohms} on its own block, wired to {@code pos} / {@code neg}. */
    void battery(InWorldNode neg, InWorldNode pos, double volts, double ohms) {
        int x = nextBlock++;
        InWorldNode bn = node(0, x), bp = node(1, x);
        builder.connect(bn, bp, ElectricalProperties.fromThevenin(ohms, volts));
        builder.defaultZeroPotential(bn, 60);
        resistor(neg, bn, WIRE);
        resistor(bp, pos, WIRE);
    }

    int index(InWorldNode n) {
        return builder.getNode(n).ordinal;
    }

    double[] solve() {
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
        return all;
    }

    /** RMS of {@code V(a) - V(b)} over the tick. */
    static double rms(double[] all, int a, int b) {
        double sum = 0;
        for (int t = 0; t < MICRO_TICKS; t++) {
            double d = all[a * MICRO_TICKS + t] - all[b * MICRO_TICKS + t];
            sum += d * d;
        }
        return Math.sqrt(sum / MICRO_TICKS);
    }

    /**
     * Skips the DC relay's one-second check (for tests about something else): as if the DC had
     * been healthy for {@link ConverterProtection#RESTART_TICKS} already.
     */
    static InverterCore primed(InverterCore core) {
        for (int i = 0; i < ConverterProtection.RESTART_TICKS; i++) {
            core.logic.dc.update(true, true);
        }
        return core;
    }

    /** Wires an inverter core: legs phase-to-neutral, DC port across a battery of {@code dcVolts}. */
    static InWorldNode[] wireInverter(SolveHarness h, InverterCore core, int x, double dcVolts, double dcOhms) {
        InWorldNode neutral = node(InverterDevice.NEUTRAL, x);
        InWorldNode[] lines = new InWorldNode[3];
        for (int i = 0; i < 3; i++) {
            lines[i] = node(InverterDevice.PHASES[i], x);
            h.forward(lines[i], neutral, core.legs[i]);
        }
        InWorldNode dcPos = node(InverterDevice.DC_POSITIVE, x), dcNeg = node(InverterDevice.DC_NEGATIVE, x);
        h.forward(dcPos, dcNeg, core.dcPort);
        if (dcVolts > 0) {
            h.battery(dcNeg, dcPos, dcVolts, dcOhms);
        }
        if (core.isForming()) {
            h.builder.defaultZeroPotential(neutral, 150);
        }
        return new InWorldNode[]{lines[0], lines[1], lines[2], neutral};
    }

    /** A stiff three-phase test grid: fixed sine EMFs behind R_ON (the legs of a spare core in their test mode). */
    static InWorldNode[] wireSineGrid(SolveHarness h, InverterCore.Leg[] legs, int x, double phaseRms, double hz,
                                      double angle, boolean acb) {
        InWorldNode star = node(9, x);
        InWorldNode[] lines = new InWorldNode[3];
        double step = 360.0 * hz / 20.0 / MICRO_TICKS;
        double[] off = InverterCore.offsets(acb);
        for (int i = 0; i < 3; i++) {
            lines[i] = node(i, x);
            legs[i].start(angle + off[i], step, Math.sqrt(2) * phaseRms, MICRO_TICKS);
            h.forward(lines[i], star, legs[i]);
        }
        h.builder.defaultZeroPotential(star, 150);
        return new InWorldNode[]{lines[0], lines[1], lines[2], star};
    }

    /** Wires a rectifier core: phases to its star point, DC port across DC+ / DC-. */
    static InWorldNode[] wireRectifier(SolveHarness h, RectifierCore core, int x) {
        InWorldNode star = node(RectifierDevice.NEUTRAL, x);
        InWorldNode[] lines = new InWorldNode[3];
        for (int i = 0; i < 3; i++) {
            lines[i] = node(RectifierDevice.PHASES[i], x);
            h.forward(lines[i], star, core.loads[i]);
        }
        h.builder.defaultZeroPotential(star, 150);
        InWorldNode dcPos = node(RectifierDevice.DC_POSITIVE, x), dcNeg = node(RectifierDevice.DC_NEGATIVE, x);
        h.forward(dcPos, dcNeg, core.dcPort);
        h.builder.defaultZeroPotential(dcNeg, 60);
        return new InWorldNode[]{lines[0], lines[1], lines[2], star, dcPos, dcNeg};
    }
}
