package com.cio.createinteroperable.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** A block on the air: a dimension and a position (immutable), the key everything in this package is kept by. */
public record RadioPlace(ResourceKey<Level> dimension, BlockPos pos) {

    public RadioPlace {
        pos = pos.immutable();
    }

    public static RadioPlace of(Level level, BlockPos pos) {
        return new RadioPlace(level.dimension(), pos);
    }
}
