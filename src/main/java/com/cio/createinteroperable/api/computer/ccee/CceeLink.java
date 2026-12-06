package com.cio.createinteroperable.api.computer.ccee;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.api.computer.ComputerLink;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.newclear.ccceaddon.registry.CCEEWireTypes;
import com.newclear.ccceaddon.util.CEEComputerHosts;
import com.newclear.ccceaddon.util.CEEHostRef;
import com.newclear.ccceaddon.util.CEEPeripheralAttachments;
import com.newclear.ccceaddon.util.CableGraph;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;

/**
 * A block's link to the ComputerCraft CEE Addon's computers. Two routes reach its
 * {@link CioPeripheral}, both over a Peripheral Cable from the block's signal node
 * (a Power Kit's signal nub, a Telephone's tap):
 * <ul>
 *     <li>{@code cee.getPeripheral(pin)} on the computer: the block entity
 *     implements the addon's {@code CEEPeripheralSource} (through the mixins in
 *     {@code mixin.ccee}), which the addon looks for at the cable's far end;</li>
 *     <li>{@code peripheral.find(...)}: every second this walks the cable to the
 *     computers on it and mounts the peripheral on a free side of each, the way
 *     the addon's own speakers appear ({@code CEEPeripheralAttachments}). Only
 *     these computers get events.</li>
 * </ul>
 *
 * <p>The cable walk and side mounting call addon internals (verified against its
 * 1.0.0+314b2cb jar), not a published API, so they are fenced: if a later addon
 * changes them, the link logs once and stops mounting, and the
 * {@code cee.getPeripheral} route (its documented interface) keeps working.</p>
 */
public final class CceeLink implements ComputerLink {

    /** How often the cable is walked for computers. */
    private static final int MOUNT_EVERY_TICKS = 20;
    private static boolean warned;

    private final SmartBlockEntity be;
    private final CioPeripheral peripheral;
    /** CEE node the Peripheral Cable attaches to, or -1 for none. */
    private final int signalNode;
    private CEEPeripheralAttachments attachments;
    private int ticks;
    private boolean broken;

    public CceeLink(SmartBlockEntity be, CioPeripheral peripheral, int signalNode) {
        this.be = be;
        this.peripheral = peripheral;
        this.signalNode = signalNode;
    }

    public CioPeripheral peripheral() {
        return peripheral;
    }

    @Override
    public void serverTick() {
        if (!(be.getLevel() instanceof ServerLevel level)) {
            return;
        }
        peripheral.serverTick();
        if (broken || signalNode < 0) {
            return;
        }
        try {
            if (ticks == 0) {
                ensureNodes(level);
            }
            if (ticks % MOUNT_EVERY_TICKS == 0) {
                mount(level);
            }
        } catch (LinkageError | RuntimeException e) {
            fail(e);
        }
        ticks++;
    }

    /**
     * Registers the block's CEE nodes, signal node included: CEE only does it from a
     * block tick scheduled on placement, so kits placed before the addon was added,
     * and the CPG blocks (whose node comes from a mixin), would have none.
     */
    private void ensureNodes(ServerLevel level) {
        BlockState state = be.getBlockState();
        if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
            device.ensureNodesExist(level, be.getBlockPos(), state);
        }
    }

    private void mount(ServerLevel level) {
        Set<CEEHostRef> hosts = new HashSet<>();
        for (InWorldNode end : CableGraph.findEndpoints(level, new InWorldNode(signalNode, be.getBlockPos()),
                CCEEWireTypes.PERIPHERAL_CABLE.get(), CEEComputerHosts::isHost)) {
            hosts.add(new CEEHostRef(end.sourcePos(), CEEComputerHosts.bayOfNode(end.id())));
        }
        if (attachments == null) {
            attachments = new CEEPeripheralAttachments(be::getBlockPos);
        }
        attachments.reconcile(level, peripheral, hosts);
    }

    @Override
    public void unload() {
        try {
            if (attachments != null) {
                attachments.detachAll();
            }
        } catch (LinkageError | RuntimeException e) {
            fail(e);
        }
        peripheral.unload();
    }

    @Override
    public void event(String name, Object... args) {
        peripheral.queue(name, args);
    }

    private void fail(Throwable e) {
        broken = true;
        if (!warned) {
            warned = true;
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: CIO blocks no longer mount on "
                    + "computers' sides (cee.getPeripheral(pin) still works)", e);
        }
    }
}
