package com.cio.createinteroperable.letterino.cpg;

import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;

import java.util.List;

/**
 * The Power Grid Letterino's block entity: the shared {@link LetterinoBlockEntity} (chain, panels,
 * power sharing, goggles) with Power Grid's {@link ElectricBehaviour} on it, which only needs a Create
 * block entity that builds a circuit. Between the two pin terminals sits one resistor, re-sized every
 * tick from the last solved voltage to draw this block's share of the chain's power (1 M&Omega; while it
 * has none), the same constant-power load the CEE {@code LetterinoDevice} makes.
 */
public class CpgLetterinoBlockEntity extends LetterinoBlockEntity implements IElectricEntity {
    private static final double R_OPEN = 1.0E6;
    private static final double R_MIN = 0.5;
    /** The supply the load is sized for while the line is dead or low. */
    private static final double MIN_SIZING_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(48.0);

    private IElectricNode left, right;
    private ElectricWire load;
    private ElectricBehaviour electric;

    public CpgLetterinoBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        electric = new ElectricBehaviour(this);
        behaviours.add(electric);
    }

    @Override
    public void buildCircuit(IElectricEntity.CircuitBuilder builder) {
        builder.setTerminalCount(2);
        left = builder.terminalNode(0);
        right = builder.terminalNode(1);
        load = builder.connect((float) R_OPEN, left, right);
    }

    @Override
    public void tick() {
        if (level != null && !level.isClientSide && left != null && right != null) {
            double volts = Math.abs(left.getVoltage() - right.getVoltage());
            if (!Double.isFinite(volts)) {
                volts = 0.0;
            }
            measured(volts);
            double watts = loadWatts();
            double resistance = R_OPEN;
            if (watts > 0.0) {
                double sizing = Math.max(MIN_SIZING_VOLTS, volts);
                resistance = Math.max(R_MIN, Math.min(R_OPEN, sizing * sizing / watts));
            }
            if (load != null && Math.abs(load.getResistance() - resistance) > resistance * 0.01) {
                load.setResistance(resistance);
            }
        }
        super.tick();
    }

    @Override
    public void remove() {
        super.remove();
        if (electric != null) {
            electric.remove();
        }
    }
}
