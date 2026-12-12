package com.cio.createinteroperable.pole.cee;

import com.cio.createinteroperable.pole.PoleChanges;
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

import java.util.ArrayList;
import java.util.List;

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

    // What preTick reads from the world, cached: re-read only when a pole changed anywhere (PoleChanges: placed,
    // state, removed, fittings, wire nodes re-synced) or while a node this pole needs isn't registered yet. No timer:
    // a bridge to a node CEE has since dropped only adds an unwired internal node (CircuitBuilder.connect adds unknown
    // nodes), which is harmless, and the node re-sync bumps the epoch anyway. Every pole doing a block, block entity
    // and node lookup each tick was 4.9 % of Roofino's server thread (spark, 2026-12-06).
    private int seenEpoch = Integer.MIN_VALUE;
    /** While the chunk is unloaded, the game time of the next check whether it is back (not every tick). */
    private long nextLoadCheck;
    private boolean pending;
    private boolean leverOn;
    private List<InWorldNode[]> riserLinks = List.of();

    public CeeUtilityPoleDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        if (pending || seenEpoch != PoleChanges.epoch()) {
            // CEE ticks devices whose chunk is unloaded: reading the world there loads the chunk synchronously.
            // Keep the cached circuit and re-read once the chunk is back (nothing can change in it meanwhile).
            long now = level.getGameTime();
            if (now < nextLoadCheck) {
                pending = true;
            } else if (level.isLoaded(pos)) {
                refresh();
            } else {
                // Unloaded: keep the cached circuit and look again in a second (2026-12-08 spark: the per-tick check
                // of every unloaded pole was 0.35 % of the server thread).
                pending = true;
                nextLoadCheck = now + 20;
            }
        }
        if (!riserLinks.isEmpty()) {
            BridgeCollector.Builder b = bridges.builder(pos);
            for (InWorldNode[] link : riserLinks) {
                b.resistor(link[0], link[1], CONTACT_RESISTANCE);
            }
        }
        if (!builtBase) {
            return;
        }
        double lever = leverOn ? CONTACT_RESISTANCE : OPEN_RESISTANCE;
        BridgeCollector.Builder b = bridges.builder(pos);
        for (boolean right : new boolean[]{false, true}) {
            b.resistor(UtilityPoleNodes.baseNub(1, right), UtilityPoleNodes.baseNub(2, right), lever);
        }
        double lamps = PoleLighting.load(level, pos);
        b.resistor(PoleLighting.PIN_1, PoleLighting.PIN_2, lamps > 0 ? PoleLighting.loadResistance(lamps) : SENSE_RESISTANCE);
    }

    /** Re-reads the block, the risers and the registered nodes. Missing nodes keep it re-reading every tick. */
    private void refresh() {
        seenEpoch = PoleChanges.epoch();
        pending = false;
        BlockState state = level.getBlockState(pos);
        boolean base = state.hasProperty(UtilityPoleBlock.SEGMENT) && state.getValue(UtilityPoleBlock.SEGMENT) == UtilityPoleSegment.BASE;
        leverOn = base && state.hasProperty(UtilityPoleBlock.LEVER) && state.getValue(UtilityPoleBlock.LEVER);
        builtBase = base && nubsRegistered();
        if (base && !builtBase) {
            pending = true;
        }
        riserLinks = riserLinks();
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
     * pins already registered as nodes (a section that just changed waits a tick: the
     * cache stays pending until they are).
     */
    private List<InWorldNode[]> riserLinks() {
        if (!(level instanceof ServerLevel server)) {
            return List.of();
        }
        UtilityPoleLayout layout = UtilityPoleBlock.layoutAt(level, pos);
        if (!layout.hasRisers()) {
            return List.of();
        }
        List<InWorldNode[]> links = new ArrayList<>();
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
            for (int pin = 0; pin < UtilityPoleRisers.PINS; pin++) {
                InWorldNode foot = new InWorldNode(UtilityPoleRisers.foot(side, pin), pos);
                InWorldNode head = new InWorldNode(UtilityPoleRisers.head(side, pin), top);
                if (data.hasNode(foot) && data.hasNode(head)) {
                    links.add(new InWorldNode[]{foot, head});
                } else {
                    pending = true;
                }
            }
        }
        return links.isEmpty() ? List.of() : List.copyOf(links);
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
