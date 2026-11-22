package com.cio.createinteroperable.mixin;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Marks a foreign block as having a dynamic shape. Vanilla refuses (at cache
 * rebuild) a block whose states have both a collision shape and an offset
 * unless it is; see {@link BlockStateOffsetAccessor}.
 */
@Mixin(BlockBehaviour.class)
public interface BlockDynamicShapeAccessor {

    @Mutable
    @Accessor("dynamicShape")
    void cio$setDynamicShape(boolean dynamicShape);
}
