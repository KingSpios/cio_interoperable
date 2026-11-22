package com.cio.createinteroperable.mixin;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lets CIO give a foreign block's states a render offset after the fact
 * &mdash; used to sit Electro Energetics' Connector flush on a Utility Pole
 * (see {@code com.cio.createinteroperable.pole.PoleInsulators}). The offset is
 * what vanilla's and Sodium's chunk meshers already apply to flowers, so the
 * model moves with no renderer of our own.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public interface BlockStateOffsetAccessor {

    @Accessor("offsetFunction")
    BlockBehaviour.OffsetFunction cio$getOffsetFunction();

    @Mutable
    @Accessor("offsetFunction")
    void cio$setOffsetFunction(BlockBehaviour.OffsetFunction offsetFunction);
}
