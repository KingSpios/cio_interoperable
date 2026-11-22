package com.cio.createinteroperable.cee;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A CIO block whose Electro Energetics node outlines (drawn while holding a wire
 * spool) should fit its model's nubs exactly. CEE itself only knows a cube
 * ({@code ElectricalDeviceBlock#getNodeSize}); {@code mixin.cee.WireSpoolNodeBoxMixin}
 * swaps in these per-axis sizes, centred on the node as before.
 */
public interface CeeNodeExtents {
    /** Outline size (block units) per axis for node {@code id}, already turned with the block's facing. */
    Vec3 getNodeExtents(Level level, BlockPos pos, BlockState state, int id);
}
