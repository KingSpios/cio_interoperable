package com.cio.createinteroperable.mixin;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

/**
 * Replaces a block entity type's valid blocks outright. NeoForge's
 * {@code BlockEntityTypeAddBlocksEvent} refuses a block that doesn't extend the common
 * superclass of the type's existing blocks; Urban Decor's stove (a plain {@code Block})
 * must join {@code urban_decor:furnace_decor} (its blocks are microwaves), so
 * {@code UrbanStoves} sets the set itself, as NeoForge's own accessor does.
 */
@Mixin(BlockEntityType.class)
public interface BlockEntityTypeValidBlocksAccessor {
    @Mutable
    @Accessor("validBlocks")
    void cio$setValidBlocks(Set<Block> blocks);
}
