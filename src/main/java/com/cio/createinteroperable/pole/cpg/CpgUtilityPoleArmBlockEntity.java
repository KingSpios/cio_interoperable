package com.cio.createinteroperable.pole.cpg;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.base.IElectric;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.wire.BaseWireEntity;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Holds the Power Grid wiring of a {@link CpgUtilityPoleArmBlock}: one isolated
 * junction node per pin, like the pole's.
 */
public class CpgUtilityPoleArmBlockEntity extends ElectricBlockEntity {
    public CpgUtilityPoleArmBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void buildCircuit(IElectricEntity.CircuitBuilder builder) {
        builder.setTerminalCount(CpgUtilityPoleArmBlock.MAX_PINS);
    }

    /** Drops (as items) the wires of pins that came off, and moves the rest to where their pins are now (server). */
    void dropLooseWires(BlockState state) {
        ElectricBehaviour behaviour = getElectricBehaviour();
        if (behaviour == null || !(state.getBlock() instanceof IElectric arm)) {
            return;
        }
        Map<BlockWireEndpoint, Set<BaseWireEntity>> connections = behaviour.getConnections();
        List<BlockWireEndpoint> loose = new ArrayList<>();
        for (BlockWireEndpoint endpoint : connections.keySet()) {
            if (arm.terminal(state, endpoint.getTerminal()) == null) {
                loose.add(endpoint);
            }
        }
        for (BlockWireEndpoint endpoint : loose) {
            for (BaseWireEntity wire : List.copyOf(connections.remove(endpoint))) {
                wire.endpointRemoved(endpoint);
            }
        }
        behaviour.refreshConnectionEntities();
    }
}
