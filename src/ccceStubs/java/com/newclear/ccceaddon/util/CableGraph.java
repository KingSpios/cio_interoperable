package com.newclear.ccceaddon.util;

import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.WireType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.function.Predicate;

/** COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's walk along Peripheral Cables. */
public final class CableGraph {
    private CableGraph() {
    }

    public static List<InWorldNode> findEndpoints(ServerLevel level, InWorldNode start, WireType cable,
                                                  Predicate<BlockEntity> endpoint) {
        throw new AssertionError("stub");
    }
}
