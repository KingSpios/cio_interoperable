package com.cio.createinteroperable.pole.cee;

import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleLayout;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.cio.createinteroperable.pole.UtilityPoleRisers;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.cio.createinteroperable.pole.UtilityPoleSegment;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import com.george_vi.electroenergetics.simulation.infrastructure.InWorldNodeData;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Electro Energetics device of a Utility Pole block or extended arm: every
 * pin its own node, joined only by the wires run between them, except in a
 * BASE's junction box. There, on each side, the nubs below and above the fuse
 * (terminals 2 and 3) are bridged while the power lever is on; off, the bridge
 * is effectively open (10 M&Omega;, the same open contact as CIO's CEE Redstone
 * Switch, which keeps the bridge in place rather than taking it away) (see
 * {@link UtilityPoleBlock}). The top nubs are the streetlighting pins
 * ({@link PoleLighting}): loaded with the lamps that draw from them, a 1 M&Omega;
 * sense tap otherwise, and their voltage published after every solve.
 */
public class CeeUtilityPoleDevice extends SimpleElectricalDevice {
    /** The lever's link, on and off. */
    static final double CONTACT_RESISTANCE = 0.01;
    static final double OPEN_RESISTANCE = 1.0e7;
    /** The streetlighting pins with no lamp drawing: a voltmeter's tap. */
    static final double SENSE_RESISTANCE = 1.0e6;

    /** Whether this tick's circuit has the box's nubs, so the solve has their voltages. */
    private boolean builtBase;

    public CeeUtilityPoleDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        BlockState state = level.getBlockState(pos);
        bridgeRisers(bridges);
        builtBase = state.hasProperty(UtilityPoleBlock.SEGMENT) && state.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.BASE
                && nubsRegistered();
        if (!builtBase) {
            return;
        }
        double lever = state.getValue(UtilityPoleBlock.LEVER) ? CONTACT_RESISTANCE : OPEN_RESISTANCE;
        BridgeCollector.Builder b = bridges.builder(pos);
        for (boolean right : new boolean[]{false, true}) {
            b.resistor(UtilityPoleNodes.baseNub(1, right), UtilityPoleNodes.baseNub(2, right), lever);
        }
        double lamps = PoleLighting.load(level, pos);
        b.resistor(PoleLighting.PIN_1, PoleLighting.PIN_2, lamps > 0 ? PoleLighting.loadResistance(lamps) : SENSE_RESISTANCE);
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        if (builtBase) {
            PoleLighting.publish(level, pos, Math.abs(results.getVoltageAt(pos, PoleLighting.PIN_1, PoleLighting.PIN_2)));
        }
    }

    /**
     * Every wire riser whose base is this block: each foot pin bridged to the head pin
     * of the same name on the riser's top (L1 to L1, ..., T to T), however many middle
     * sections lie between; a lone section bridges its own foot to its own head. Only
     * pins already registered as nodes (a section that just changed waits a tick).
     */
    private void bridgeRisers(BridgeCollector bridges) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        UtilityPoleLayout layout = UtilityPoleBlock.layoutAt(level, pos);
        if (!layout.hasRisers()) {
            return;
        }
        InfrastructureSavedData data = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            UtilityPoleRisers.Section section = UtilityPoleRisers.section(level, pos, layout, side);
            if (section == null || !section.foot) {
                continue;
            }
            BlockPos top = UtilityPoleRisers.top(level, pos, side);
            if (data == null) {
                data = InfrastructureSavedData.load(server);
            }
            BridgeCollector.Builder b = bridges.builder(pos);
            for (int pin = 0; pin < UtilityPoleRisers.PINS; pin++) {
                InWorldNode foot = new InWorldNode(UtilityPoleRisers.foot(side, pin), pos);
                InWorldNode head = new InWorldNode(UtilityPoleRisers.head(side, pin), top);
                if (data.hasNode(foot) && data.hasNode(head)) {
                    b.resistor(foot, head, CONTACT_RESISTANCE);
                }
            }
        }
    }

    /**
     * Whether the box's nubs are already wire nodes: a block that just became a
     * BASE registers them on its next tick, and the bridges wait for that.
     */
    private boolean nubsRegistered() {
        if (!(level instanceof ServerLevel server)) {
            return false;
        }
        int found = 0;
        // InWorldNodeData.id is CEE's world-wide node index; the block's own id is node.node.id().
        for (InWorldNodeData node : InfrastructureSavedData.load(server).getNodesAt(pos)) {
            int id = node.node.id();
            if (id >= 0 && id < UtilityPoleNodes.BASE_NUBS) {
                found++;
            }
        }
        return found == UtilityPoleNodes.BASE_NUBS;
    }

    @Override
    public void read(CompoundTag tag) {
    }

    @Override
    public void write(CompoundTag tag) {
    }
}
