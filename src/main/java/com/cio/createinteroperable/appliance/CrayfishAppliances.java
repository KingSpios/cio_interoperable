package com.cio.createinteroperable.appliance;

import com.mrcrayfish.furniture.refurbished.blockentity.FreezerBlockEntity;
import com.mrcrayfish.furniture.refurbished.blockentity.FridgeBlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Refurbished Furniture's fridge and freezer in the universal wrapper. The fridge
 * has no power of its own, so it is always running; the freezer runs while a Power
 * Kit powers it and its switch is on. Only ever created with Refurbished
 * Furniture installed (registered by {@code RefurbishedFurnitureModule}).
 */
public final class CrayfishAppliances implements ApplianceAdapter {
    private CrayfishAppliances() {
    }

    public static ApplianceAdapter create() {
        return new CrayfishAppliances();
    }

    @Override
    public String addon() {
        return "Refurbished Furniture";
    }

    @Nullable
    @Override
    public ApplianceKind kind(BlockEntity be) {
        if (be instanceof FridgeBlockEntity) {
            return ApplianceKind.FRIDGE;
        }
        return be instanceof FreezerBlockEntity ? ApplianceKind.FREEZER : null;
    }

    @Override
    public Container items(BlockEntity be) {
        return (Container) be;
    }

    @Override
    public boolean running(BlockEntity be) {
        return !(be instanceof FreezerBlockEntity freezer) || freezer.isNodePowered() && freezer.isDeviceEnabled();
    }
}
