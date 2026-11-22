package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.appliance.ApplianceAdapter;
import com.cio.createinteroperable.appliance.ApplianceKind;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Urban Decor's fridge and freezer in the universal wrapper. They share a block
 * entity class with the cupboards and the like, so the block tells them apart.
 * Both are Power Kit appliances ({@link UrbanCold}): they run (cool) only while powered.
 */
public final class UrbanDecorAppliances implements ApplianceAdapter {
    private static final String STORAGE = "net.yirmiri.urban_decor.common.block_entity.entity.StorageDecorBlockEntity";

    @Override
    public String addon() {
        return "Urban Decor";
    }

    @Nullable
    @Override
    public ApplianceKind kind(BlockEntity be) {
        if (!(be instanceof Container) || !be.getClass().getName().equals(STORAGE)) {
            return null;
        }
        UrbanFixtures.Kind kind = UrbanFixtures.kindOf(be.getBlockState());
        if (kind == UrbanFixtures.Kind.FRIDGE) {
            return ApplianceKind.FRIDGE;
        }
        return kind == UrbanFixtures.Kind.FREEZER ? ApplianceKind.FREEZER : null;
    }

    @Override
    public Container items(BlockEntity be) {
        return (Container) be;
    }

    @Override
    public boolean running(BlockEntity be) {
        return be instanceof UrbanCold cold && cold.cio$coldRunning();
    }
}
