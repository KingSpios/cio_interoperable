package com.cio.createinteroperable.letsdo;

import com.cio.createinteroperable.appliance.ApplianceAdapter;
import com.cio.createinteroperable.appliance.ApplianceKind;
import com.cio.createinteroperable.grid.ApplianceNode;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Let's Do's fridge in the universal wrapper: Beachparty's Mini Fridge (Let's Do has no
 * freezer). It is a Power Kit appliance already ({@code MiniFridgeNodeMixin}, or Crayfish's grid
 * through {@code MiniFridgeBlockEntityMixin}, both ending in its {@link ApplianceNode}), so it
 * runs (cools, and the fridge transforms count) only while powered. Matched by class name: no
 * compile dependency on Beachparty.
 */
public final class LetsDoAppliances implements ApplianceAdapter {
    private static final String MINI_FRIDGE = "net.satisfy.beachparty.core.block.entity.MiniFridgeBlockEntity";

    @Override
    public String addon() {
        return "Let's Do";
    }

    @Nullable
    @Override
    public ApplianceKind kind(BlockEntity be) {
        return be instanceof Container && be.getClass().getName().equals(MINI_FRIDGE) ? ApplianceKind.FRIDGE : null;
    }

    @Override
    public Container items(BlockEntity be) {
        return (Container) be;
    }

    @Override
    public boolean running(BlockEntity be) {
        return be instanceof ApplianceNode node && node.appliancePowered();
    }
}
