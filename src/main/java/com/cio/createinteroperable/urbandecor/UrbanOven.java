package com.cio.createinteroperable.urbandecor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the oven's power node ({@code UrbanOvenNodeMixin}, on Urban Decor's smoker
 * block entity) lets the oven's ticker ({@code UrbanOvenBlockMixin}) ask of it.
 */
public interface UrbanOven {

    /**
     * Called before every tick of the smoker block entity. Keeps a powered oven
     * lit (so it cooks without fuel) and a dead one cold. @return false to skip
     * the ordinary furnace tick this time.
     */
    boolean cio$ovenTick(Level level, BlockPos pos, BlockState state);
}
