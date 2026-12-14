package com.cio.createinteroperable.bridge;

import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.FloatingNode;
import org.patryk3211.powergrid.electricity.sim.node.ProvidedVoltageSourceCoupling;
import org.patryk3211.powergrid.electricity.sim.special.PNJunctionWire;
import org.patryk3211.powergrid.electricity.base.IElectricEntity.CircuitBuilder;

import java.util.function.BooleanSupplier;

/**
 * The Power Grid half of a coupling: the adapter between {@link GridCoupling} and a coupler's PG circuit.
 * No maths here. It builds the circuit, records the drive each PG solve was given (for
 * {@link GridCoupling.PgSide}), and applies each {@link GridCoupling.Step}.
 *
 * <p>Circuit: + terminal, then one of three switched branches to an inner node, then the coupling
 * source to the - terminal. The branches are a forward diode (CPG -&gt; CEE), a reverse diode (CEE -&gt;
 * CPG) and a plain wire (AC mirror and open). The diodes are Power Grid's own junction model, solved
 * inside each PG tick, with PG's diode component's silicon and a series resistance fit for a large
 * connector.</p>
 */
public final class PgCouplingPort {
    /** PG's own diode component's silicon (saturation current, ideality), as a large connector (low series resistance). */
    private static final double DIODE_IS = 5.47e-9;
    private static final double DIODE_RS = 0.001;
    private static final double DIODE_TEMP = 22.0;
    private static final double DIODE_N = 1.783;
    private static final float SWITCH_OHMS = 0.001f;

    private ProvidedVoltageSourceCoupling coupling;
    private SwitchedWire forwardSwitch;
    private SwitchedWire reverseSwitch;
    private SwitchedWire wireSwitch;

    /** What PG is handed for its next solve. */
    private double emf = 0;
    private double rho = GridCoupling.SENSE;
    /** What the providers last returned: the drive behind the PG solve now readable. */
    private double solvedEmf = 0;
    private double solvedRho = GridCoupling.SENSE;

    /**
     * Builds the coupling into the block's PG circuit. {@code live} says whether the engine's drive may
     * be applied (the coupler is closed and has found its CEE half this session); otherwise PG sees the
     * passive tap, so nothing low-resistance is applied before anything has been measured.
     */
    public void build(CircuitBuilder builder, BooleanSupplier live) {
        builder.setTerminalCount(2);
        FloatingNode plus = builder.terminalNode(0);
        FloatingNode minus = builder.terminalNode(1);
        FloatingNode inner = builder.addInternalNode();
        coupling = builder.addInternalNode(ProvidedVoltageSourceCoupling.class,
                inner, minus, InteroperableDevice.SENSE_RESISTANCE);
        FloatingNode afterForward = builder.addInternalNode();
        FloatingNode afterReverse = builder.addInternalNode();
        builder.add(new PNJunctionWire(DIODE_IS, DIODE_RS, DIODE_TEMP, DIODE_N, plus, afterForward));   // anode at +
        forwardSwitch = builder.connectSwitch(SWITCH_OHMS, afterForward, inner, false);
        builder.add(new PNJunctionWire(DIODE_IS, DIODE_RS, DIODE_TEMP, DIODE_N, inner, afterReverse));  // anode inside
        reverseSwitch = builder.connectSwitch(SWITCH_OHMS, afterReverse, plus, false);
        wireSwitch = builder.connectSwitch(SWITCH_OHMS, plus, inner, true);
        // Read before every PG solve; what they return is recorded as the drive behind that solve.
        coupling.setVoltageProvider(() -> solvedEmf = live.getAsBoolean() ? emf : 0.0);
        coupling.setResistanceProvider(() -> solvedRho = live.getAsBoolean() ? rho : GridCoupling.SENSE);
    }

    public boolean built() {
        return coupling != null;
    }

    /** This tick's PG solve at the coupling source (inside the diode), with the drive it was solved with. */
    public GridCoupling.PgSide read() {
        double v = coupling.getPositive().getVoltage() - coupling.getNegative().getVoltage();
        double i = coupling.getCurrent();       // into the + terminal: from PG into the coupler
        return new GridCoupling.PgSide(v, i, solvedEmf, solvedRho);
    }

    /** Hands PG its next drive and sets the branches. */
    public void apply(GridCoupling.Step step) {
        emf = step.drive().pgEmf();
        rho = step.drive().pgResistance();
        if (forwardSwitch != null) {
            forwardSwitch.setState(step.forwardDiode());
            reverseSwitch.setState(step.reverseDiode());
            wireSwitch.setState(step.plainWire());
        }
    }
}
