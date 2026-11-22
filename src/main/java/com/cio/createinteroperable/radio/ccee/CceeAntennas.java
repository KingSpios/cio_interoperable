package com.cio.createinteroperable.radio.ccee;

import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.RadioSpeaker;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.newclear.ccceaddon.block.CEERadioDishBlock;
import com.newclear.ccceaddon.block.entity.CEERadioAntennaBlockEntity;
import com.newclear.ccceaddon.block.entity.CEESpeakerBlockEntity;
import com.newclear.ccceaddon.registry.CCEEWireTypes;
import com.newclear.ccceaddon.util.CEEComputerHosts;
import com.newclear.ccceaddon.util.CEERadioLink;
import com.newclear.ccceaddon.util.CableGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The ComputerCraft CEE Addon's antennas, by its own rules (read from its 1.0.0+314b2cb jar, as
 * its Radio Modem applies them): which antennas a pin is wired to, where they are on the air, and
 * which way a dish aims. Addon internals: callers fence every call.
 */
public final class CceeAntennas {
    /** The Radio Modem's own limit per pin. */
    public static final int MAX_ANTENNAS = 8;
    /** Most speakers a receiver's speaker pin feeds. */
    public static final int MAX_SPEAKERS = 8;
    /** Most wire nodes a receiver's antenna or speaker walk visits. */
    private static final int MAX_WIRE_NODES = 256;

    private CceeAntennas() {
    }

    /**
     * Antennas and dishes down Peripheral Cables from node {@code node} of the block at
     * {@code pos} (as a modem's pins find them), at most 8, by position. Callers pick TX or RX.
     */
    public static List<CEERadioAntennaBlockEntity> cabled(ServerLevel level, BlockPos pos, int node) {
        List<CEERadioAntennaBlockEntity> found = new ArrayList<>();
        for (InWorldNode far : CableGraph.findEndpoints(level, new InWorldNode(node, pos),
                CCEEWireTypes.PERIPHERAL_CABLE.get(),
                be -> be instanceof CEERadioAntennaBlockEntity || CEEComputerHosts.isHost(be))) {
            BlockPos at = far.sourcePos();
            if (level.isLoaded(at) && level.getBlockEntity(at) instanceof CEERadioAntennaBlockEntity antenna
                    && !found.contains(antenna)) {
                found.add(antenna);
                if (found.size() >= MAX_ANTENNAS) {
                    break;
                }
            }
        }
        found.sort((a, b) -> Long.compare(a.getBlockPos().asLong(), b.getBlockPos().asLong()));
        return found;
    }

    /**
     * The RX antennas and dishes wired to node {@code node} of the block at {@code pos}, by
     * position, at most 8 (as a modem's RX pin), for a radio receiver. Unlike a phone's pins this
     * follows <b>any</b> CEE wire, not only Peripheral Cable: the addon's own {@code CableGraph}
     * walk keeps to the one wire type it is given, so an antenna on ordinary CEE wire was never
     * found. Passes through connectors; an antenna ends a branch.
     */
    public static List<BlockPos> wiredRx(ServerLevel level, BlockPos pos, int node) {
        InfrastructureSavedData wires = InfrastructureSavedData.load(level);
        InWorldNode start = new InWorldNode(node, pos);
        Set<InWorldNode> visited = new HashSet<>();
        Deque<InWorldNode> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);
        List<BlockPos> out = new ArrayList<>();
        while (!queue.isEmpty() && visited.size() < MAX_WIRE_NODES && out.size() < MAX_ANTENNAS) {
            InWorldNode current = queue.poll();
            for (InWorldNodeConnection connection : wires.getConnections(current)) {
                InWorldNode next = connection.node1().equals(current) ? connection.node2() : connection.node1();
                if (!visited.add(next) || !level.isLoaded(next.sourcePos())) {
                    continue;
                }
                if (level.getBlockEntity(next.sourcePos()) instanceof CEERadioAntennaBlockEntity antenna) {
                    BlockPos at = antenna.getBlockPos().immutable();
                    if (!antenna.isTransmitter() && !out.contains(at) && out.size() < MAX_ANTENNAS) {
                        out.add(at);
                    }
                    continue;
                }
                queue.add(next);
            }
        }
        out.sort((a, b) -> Long.compare(a.asLong(), b.asLong()));
        return out;
    }

    /**
     * The speakers wired to node {@code node} of the block at {@code pos} along any CEE wire that
     * can sound now, by position, at most 8 (a radio receiver's speaker pin): the addon's Electric
     * Speakers with supply voltage, and CIO's live {@link RadioSpeaker}s (Urban Decor's). Passes
     * through connectors; a speaker, live or not, ends a branch.
     */
    public static List<BlockPos> wiredSpeakers(ServerLevel level, BlockPos pos, int node) {
        InfrastructureSavedData wires = InfrastructureSavedData.load(level);
        InWorldNode start = new InWorldNode(node, pos);
        Set<InWorldNode> visited = new HashSet<>();
        Deque<InWorldNode> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);
        List<BlockPos> out = new ArrayList<>();
        while (!queue.isEmpty() && visited.size() < MAX_WIRE_NODES && out.size() < MAX_SPEAKERS) {
            InWorldNode current = queue.poll();
            for (InWorldNodeConnection connection : wires.getConnections(current)) {
                InWorldNode next = connection.node1().equals(current) ? connection.node2() : connection.node1();
                if (!visited.add(next) || !level.isLoaded(next.sourcePos())) {
                    continue;
                }
                BlockEntity be = level.getBlockEntity(next.sourcePos());
                boolean addon = be instanceof CEESpeakerBlockEntity;
                if (addon || be instanceof RadioSpeaker) {
                    BlockPos at = be.getBlockPos().immutable();
                    boolean live = addon ? ((CEESpeakerBlockEntity) be).isGatePowered() : ((RadioSpeaker) be).cio$speakerLive();
                    if (live && !out.contains(at) && out.size() < MAX_SPEAKERS) {
                        out.add(at);
                    }
                    continue;
                }
                queue.add(next);
            }
        }
        out.sort((a, b) -> Long.compare(a.asLong(), b.asLong()));
        return out;
    }

    /** The antennas at {@code antennas} on the air: positions and beams. */
    public static Antennas of(ServerLevel level, List<BlockPos> antennas) {
        return new Antennas(world(level, antennas), axes(level, antennas));
    }

    /** Each antenna's position on the air (the addon maps moving sub-levels onto the world). */
    public static List<Vec3> world(ServerLevel level, List<BlockPos> antennas) {
        List<Vec3> out = new ArrayList<>(antennas.size());
        for (BlockPos at : antennas) {
            out.add(CEERadioLink.worldPos(level, at));
        }
        return out;
    }

    /** Each antenna's beam axis, null for an omni antenna: the Radio Modem's own computation. */
    public static List<Vec3> axes(ServerLevel level, List<BlockPos> antennas) {
        List<Vec3> out = new ArrayList<>(antennas.size());
        for (BlockPos at : antennas) {
            BlockState state = level.isLoaded(at) ? level.getBlockState(at) : null;
            Direction aim = state == null ? null : CEERadioDishBlock.aim(state);
            if (aim == null) {
                out.add(null);
            } else {
                int size = CEERadioDishBlock.size(state);
                Vec3 centre = Vec3.atCenterOf(at);
                out.add(CEERadioLink.project(level, centre.add(aim.getStepX() * size, aim.getStepY() * size, aim.getStepZ() * size))
                        .subtract(CEERadioLink.worldPos(level, at)));
            }
        }
        return out;
    }

    /** A dish's size (0 for an antenna). */
    public static int dishSize(ServerLevel level, BlockPos at) {
        return level.isLoaded(at) ? CEERadioDishBlock.size(level.getBlockState(at)) : 0;
    }
}
