package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.letsdo.LetsDoLampBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The power node of an Urban Decor stainless steel lantern: the Let's Do lamp's
 * node ({@link LetsDoLampBlockEntity}) under its own block entity type, so it has
 * its own rated load (6 W, twice a Refurbished Furniture ceiling light, see
 * {@code ApplianceLoads}) and its own renderer for the light rays.
 */
public class UrbanLanternBlockEntity extends LetsDoLampBlockEntity {
    public UrbanLanternBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_LANTERN.get(), pos, state);
    }

    /** A lantern is always switched on, so a linked one asks for its load whether or not the grid powers it right now. */
    @Override
    public boolean cio$isConsuming() {
        return isSwitchedOn();
    }
}
