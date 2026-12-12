package com.cio.createinteroperable.pole;

import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * The Electro Energetics pole's {@link UtilityPoleFittings}. Deliberately not a
 * SmartBlockEntity: it never ticks, so a long line of poles costs nothing (CEE
 * keeps the wire nodes itself).
 */
public class UtilityPoleBlockEntity extends SyncedBlockEntity implements UtilityPoleFittings {
    private volatile UtilityPoleLayout layout = UtilityPoleLayout.EMPTY;
    private volatile UtilityPoleSigns signs = UtilityPoleSigns.EMPTY;
    @Nullable
    private volatile Block wood;

    public UtilityPoleBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public UtilityPoleLayout layout() {
        return layout;
    }

    @Override
    public void setLayout(UtilityPoleLayout layout) {
        if (!layout.equals(this.layout)) {
            this.layout = layout;
            PoleChanges.bump();
            notifyUpdate();
        }
    }

    @Override
    public UtilityPoleSigns signs() {
        return signs;
    }

    @Override
    public void setSigns(UtilityPoleSigns signs) {
        if (!signs.equals(this.signs)) {
            this.signs = signs;
            notifyUpdate();
        }
    }

    @Nullable
    @Override
    public Block wood() {
        return wood;
    }

    @Override
    public void setWood(@Nullable Block wood) {
        if (wood != this.wood) {
            this.wood = wood;
            notifyUpdate();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        UtilityPoleFittings.save(tag, layout, signs, wood);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        UtilityPoleLayout old = layout;
        layout = UtilityPoleFittings.loadLayout(tag);
        // Only a live server-side change (a /data edit, a contraption landing) moves the epoch: a chunk load (level
        // still null) or a client sync must not, or every CEE pole re-reads the world, loading its chunk, which loads
        // more pole block entities, which bump again (0.1.475 Roofino spark: 34 % of the server thread in chunk waits).
        if (level != null && !level.isClientSide && !layout.equals(old)) {
            PoleChanges.bump();
        }
        signs = UtilityPoleFittings.loadSigns(tag);
        wood = UtilityPoleFittings.loadWood(tag);
    }

    /** A synced change re-meshes the pole (and its extended arms next door): the block state alone doesn't change. */
    @Override
    public void readClient(CompoundTag tag, HolderLookup.Provider registries) {
        UtilityPoleLayout layoutBefore = layout;
        int signsBefore = signs.sides();
        Block woodBefore = wood;
        super.readClient(tag, registries);
        if (level != null && (!layoutBefore.equals(layout) || signsBefore != signs.sides() || !Objects.equals(woodBefore, wood))) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }
}
