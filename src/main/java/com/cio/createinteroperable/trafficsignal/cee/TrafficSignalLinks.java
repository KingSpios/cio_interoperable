package com.cio.createinteroperable.trafficsignal.cee;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which Traffic Signals share a data line with a signal: every signal whose data pin is reached
 * from this one's along any Electro Energetics wire (plain wire or the ComputerCraft CEE Addon's
 * Peripheral Cable) through connectors, poles and other signals' data pins. Another signal's
 * supply pins end a branch, so a power line never links signals.
 */
final class TrafficSignalLinks {
    static final int MAX_LINKS = 16;
    private static final int MAX_WIRE_NODES = 256;

    private TrafficSignalLinks() {
    }

    /** The linked signals' positions, nearest first, without {@code pos} itself. */
    static List<BlockPos> scan(ServerLevel level, BlockPos pos) {
        InfrastructureSavedData wires = InfrastructureSavedData.load(level);
        InWorldNode start = new InWorldNode(TrafficSignal.DATA, pos);
        Set<InWorldNode> visited = new HashSet<>();
        Deque<InWorldNode> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);
        List<BlockPos> out = new ArrayList<>();
        while (!queue.isEmpty() && visited.size() < MAX_WIRE_NODES && out.size() < MAX_LINKS) {
            InWorldNode current = queue.poll();
            for (InWorldNodeConnection connection : wires.getConnections(current)) {
                InWorldNode next = connection.node1().equals(current) ? connection.node2() : connection.node1();
                if (!visited.add(next) || !level.isLoaded(next.sourcePos())) {
                    continue;
                }
                if (level.getBlockEntity(next.sourcePos()) instanceof TrafficSignalBlockEntity) {
                    if (next.id() != TrafficSignal.DATA) {
                        continue; // a supply pin: not a data line
                    }
                    BlockPos at = next.sourcePos().immutable();
                    if (!at.equals(pos) && !out.contains(at)) {
                        out.add(at);
                    }
                }
                queue.add(next);
            }
        }
        out.sort(Comparator.comparingDouble(p -> p.distSqr(pos)));
        return out;
    }
}
