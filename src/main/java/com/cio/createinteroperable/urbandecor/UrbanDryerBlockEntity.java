package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The drum of an Urban Decor dryer: the {@link UrbanWashingMachineBlockEntity}
 * with no water and no watery sounds, and a different treatment. A finished
 * cycle adds Protection to every item that can take it, keeping every
 * enchantment the item already has. An item that already has Protection, or an
 * enchantment that cannot sit beside it (Fire, Blast or Projectile Protection),
 * is left as it was, and so is anything Protection does not apply to.
 */
public class UrbanDryerBlockEntity extends UrbanWashingMachineBlockEntity {
    /** The level added; an item already carrying Protection keeps its own. */
    private static final int PROTECTION_LEVEL = 1;

    public UrbanDryerBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_DRYER.get(), pos, state);
    }

    @Override
    protected boolean usesWater() {
        return false;
    }

    @Override
    protected String blockNameKey() {
        return "block.urban_decor.dryer";
    }

    @Override
    protected void treatItem(ServerLevel level, ItemStack stack) {
        Holder<Enchantment> protection = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.PROTECTION);
        if (!protection.value().isSupportedItem(stack)) {
            return;
        }
        EnchantmentHelper.updateEnchantments(stack, enchants -> {
            if (enchants.getLevel(protection) > 0) {
                return;
            }
            for (Holder<Enchantment> existing : enchants.keySet()) {
                if (!Enchantment.areCompatible(protection, existing)) {
                    return;
                }
            }
            enchants.set(protection, Math.min(PROTECTION_LEVEL, protection.value().getMaxLevel()));
        });
    }
}
