package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The drum of an Urban Decor dishwasher: the washing machine's drum (piped water,
 * Power Kit power, the same panel) for tools and weapons instead of wearables. A
 * cycle washes them as the washing machine does (curses off, durability topped up)
 * and adds Efficiency I to tools, Unbreaking I to weapons, where the item can take
 * it ({@link DishwasherTools}).
 */
public class UrbanDishwasherBlockEntity extends UrbanWashingMachineBlockEntity {

    public UrbanDishwasherBlockEntity(BlockPos pos, BlockState state) {
        super(CIOBlockEntities.URBAN_DISHWASHER.get(), pos, state);
    }

    @Override
    protected int mode() {
        return MODE_TOOLS;
    }

    @Override
    protected String blockNameKey() {
        return "block.urban_decor.dishwasher";
    }

    @Override
    protected void treatItem(ServerLevel level, ItemStack stack) {
        super.treatItem(level, stack);
        Holder<Enchantment> enchantment = DishwasherTools.enhancement(level.registryAccess(), stack);
        if (enchantment != null) {
            EnchantmentHelper.updateEnchantments(stack, enchants -> enchants.set(enchantment, 1));
        }
    }
}
