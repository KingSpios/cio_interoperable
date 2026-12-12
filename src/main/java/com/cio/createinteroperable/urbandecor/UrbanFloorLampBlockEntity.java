package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.letsdo.LetsDoLampBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The power node of an Urban Decor floor lamp: the Let's Do lamp's node
 * ({@link LetsDoLampBlockEntity}) under its own block entity type, so it has its
 * own rated load (see {@code ApplianceLoads}) and its own renderer for the node
 * marker. It sits on the upper half only, the half that holds the {@code lit}
 * blockstate, casts the light and takes the click.
 */
public class UrbanFloorLampBlockEntity extends LetsDoLampBlockEntity {
    public UrbanFloorLampBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_FLOOR_LAMP.get(), pos, state);
    }
}
