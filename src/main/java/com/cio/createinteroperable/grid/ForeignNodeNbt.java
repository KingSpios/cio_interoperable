package com.cio.createinteroperable.grid;

import net.minecraft.nbt.CompoundTag;

/**
 * A third-party block entity's Crayfish node data, saved by whichever CIO mixin owns the block
 * entity's {@code saveAdditional} / {@code loadAdditional} when the block entity declares none of
 * its own to inject into (Urban Decor's speaker). The Crayfish adapter mixin implements it, so
 * the owner never touches a Crayfish type: no Crayfish, not implemented, nothing saved.
 */
public interface ForeignNodeNbt {

    void cio$writeNodeNbt(CompoundTag tag);

    void cio$readNodeNbt(CompoundTag tag);
}
