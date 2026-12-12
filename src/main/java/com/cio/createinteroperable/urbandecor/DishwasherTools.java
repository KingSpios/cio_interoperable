package com.cio.createinteroperable.urbandecor;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jetbrains.annotations.Nullable;

/**
 * What a dishwasher cycle does to a tool or a weapon: Efficiency I to the tools
 * that can take it (pickaxes, axes, shovels, hoes, shears), Unbreaking I to the
 * weapons (swords, tridents, maces, bows, crossbows); shields are left alone. The
 * dishwasher takes any tool or weapon ({@link #isToolOrWeapon}): every cycle also
 * washes it like the washing machine does (curses off, durability topped up), and
 * adds the enhancement where {@link #enhancement} has one to give.
 */
public final class DishwasherTools {
    private DishwasherTools() {
    }

    private static boolean isTool(Item item) {
        return item instanceof DiggerItem || item instanceof ShearsItem;
    }

    private static boolean isWeapon(Item item) {
        return item instanceof SwordItem || item instanceof TridentItem || item instanceof MaceItem
                || item instanceof BowItem || item instanceof CrossbowItem;
    }

    /** Whether the dishwasher takes the item: any tool or weapon, enhanceable or not. */
    public static boolean isToolOrWeapon(ItemStack stack) {
        Item item = stack.getItem();
        return !stack.isEmpty() && !(item instanceof ShieldItem) && (isTool(item) || isWeapon(item));
    }

    /**
     * The enchantment (at level 1) a cycle would add to this item, or null if it
     * is not a tool or weapon, cannot take the enchantment, already has it, or
     * carries one it cannot sit beside.
     */
    @Nullable
    public static Holder<Enchantment> enhancement(RegistryAccess access, ItemStack stack) {
        Item item = stack.getItem();
        if (stack.isEmpty() || item instanceof ShieldItem) {
            return null;
        }
        // An axe is a digger and a weapon; as a tool it gets Efficiency.
        ResourceKey<Enchantment> wanted = isTool(item) ? Enchantments.EFFICIENCY
                : isWeapon(item) ? Enchantments.UNBREAKING : null;
        if (wanted == null) {
            return null;
        }
        Holder<Enchantment> enchantment = access.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(wanted);
        if (!enchantment.value().isSupportedItem(stack)) {
            return null;
        }
        ItemEnchantments existing = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        if (existing.getLevel(enchantment) > 0) {
            return null;
        }
        for (Holder<Enchantment> other : existing.keySet()) {
            if (!Enchantment.areCompatible(enchantment, other)) {
                return null;
            }
        }
        return enchantment;
    }
}
