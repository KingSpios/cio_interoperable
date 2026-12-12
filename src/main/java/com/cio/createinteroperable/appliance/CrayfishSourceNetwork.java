package com.cio.createinteroperable.appliance;

import com.cio.createinteroperable.grid.ApplianceLoads;
import com.mrcrayfish.furniture.refurbished.electricity.IElectricityNode;
import com.mrcrayfish.furniture.refurbished.electricity.ISourceNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * The appliances a Power Kit board (PG or CEE, both via the Crayfish {@code ISourceNode} mixins) powers, remembered
 * between ticks. Crayfish clears every node's "receiving power" each tick, so the board must raise it again every
 * tick, but the walk that finds those nodes ({@code searchNodeNetwork}) only needs repeating when the wiring may have
 * changed. Roofino spark (2026-12-08): the per-tick walk was 0.6 % of the server thread for a handful of boards.
 *
 * <p>The walk is redone every {@link com.cio.createinteroperable.grid.ApplianceSource#CONFLICT_CHECK_TICKS} ticks
 * (staggered per board, on the same beat as the board-conflict check), so a newly linked appliance powers up within
 * half a second. Between walks a broken appliance is skipped ({@code isRemoved}); its spec is looked up again each
 * tick, so a block entity replaced in place is re-read.</p>
 */
public final class CrayfishSourceNetwork {
    private List<IElectricityNode> nodes = List.of();
    private boolean walked;
    private int walkedRange;

    /** The appliance nodes within {@code range} of {@code origin}, walked again if {@code rewalk} or never walked. */
    public List<IElectricityNode> nodes(ISourceNode source, BlockEntity board, BlockPos origin, int range, boolean rewalk) {
        if (rewalk || !walked || range != walkedRange) {
            List<IElectricityNode> found = new ArrayList<>();
            for (IElectricityNode node : source.searchNodeNetwork(false).nodes()) {
                BlockEntity owner = node.getNodeOwner();
                if (owner == board || !withinRange(origin, node.getNodePosition(), range)) {
                    continue;
                }
                if (ApplianceLoads.lookup(owner) != null) {
                    found.add(node);
                }
            }
            nodes = found;
            walked = true;
            walkedRange = range;
        }
        return nodes;
    }

    /** Forget the last walk (the board's state changed in a way that may change its network). */
    public void invalidate() {
        walked = false;
    }

    private static boolean withinRange(BlockPos origin, BlockPos other, int range) {
        int dx = Math.abs(other.getX() - origin.getX());
        int dy = Math.abs(other.getY() - origin.getY());
        int dz = Math.abs(other.getZ() - origin.getZ());
        return Math.max(dx, Math.max(dy, dz)) <= range;
    }
}
