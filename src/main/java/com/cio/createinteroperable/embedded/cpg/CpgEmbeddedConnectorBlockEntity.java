package com.cio.createinteroperable.embedded.cpg;

import com.cio.createinteroperable.cpg.CIODoubleConnectorBlockEntity;
import com.cio.createinteroperable.embedded.EmbeddedCasing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** The CPG Double Connector's two unjoined terminals, plus the Embedded Connector's {@link EmbeddedCasing}. */
public class CpgEmbeddedConnectorBlockEntity extends CIODoubleConnectorBlockEntity implements EmbeddedCasing.Holder {
    private final EmbeddedCasing casing = new EmbeddedCasing();

    public CpgEmbeddedConnectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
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
