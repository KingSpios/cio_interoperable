package com.cio.createinteroperable.embedded.cpg;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;

/** The Embedded Connector's casing and unjoined terminals, twenty of them: the Large Embedded Panel's pins. */
public class CpgLargeEmbeddedPanelBlockEntity extends CpgEmbeddedConnectorBlockEntity {
    public static final int TERMINALS = 20;

    public CpgLargeEmbeddedPanelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void buildCircuit(IElectricEntity.CircuitBuilder builder) {
        builder.setTerminalCount(TERMINALS);
    }
}
