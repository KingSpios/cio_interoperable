package com.cio.createinteroperable.mixin;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets CIO change a foreign block's default state after its own constructor has
 * run &mdash; used to start Urban Decor's radiator at COLD (see
 * {@code mixin.urbandecor.UrbanRadiatorBlockMixin}). Inherited members cannot be
 * {@code @Shadow}ed from a mixin on the subclass, hence this on {@link Block} itself.
 */
@Mixin(Block.class)
public interface BlockDefaultStateInvoker {

    @Invoker("registerDefaultState")
    void cio$registerDefaultState(BlockState state);
}
