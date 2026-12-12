package com.cio.createinteroperable.embedded.cee;

import com.cio.createinteroperable.embedded.EmbeddedCasing;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Holds the CEE Embedded Connector's {@link EmbeddedCasing}; the wiring lives in CEE's own device data. */
public class CeeEmbeddedConnectorBlockEntity extends SmartBlockEntity implements EmbeddedCasing.Holder {
    private final EmbeddedCasing casing = new EmbeddedCasing();

    public CeeEmbeddedConnectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public EmbeddedCasing casing() {
        return casing;
    }

    @Override
    public void casingChanged() {
        notifyUpdate();
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (casing.read(tag, registries) && clientPacket && level != null) {
            // The model reads the casing when the chunk is meshed: re-mesh it.
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        casing.write(tag, registries);
    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        casing.writeSafe(tag, registries);
    }
}
