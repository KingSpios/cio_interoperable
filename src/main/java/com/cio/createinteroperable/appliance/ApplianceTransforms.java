package com.cio.createinteroperable.appliance;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What fridges and freezers do to the items in them, written once for every
 * addon's appliance ({@link ApplianceAdapter}):
 * <ul>
 *   <li>freezer: a bucket of water becomes ice (the bucket stays, empty), a
 *   water bottle becomes a Potion of Fire Resistance;</li>
 *   <li>fridge: a water bottle becomes a random good potion.</li>
 * </ul>
 * Each item carries its own timer in its {@code custom_data} ({@link #TAG}): a
 * random 3 to 5 minutes of the appliance <em>running</em> (it only counts while it
 * does), fixed when the item first starts counting. Potions and buckets of water
 * do not stack, so no timer ever splits a stack.
 */
public final class ApplianceTransforms {
    public static final String TAG = "cio_transform";
    private static final int MIN_TICKS = 3 * 60 * 20;
    private static final int MAX_TICKS = 5 * 60 * 20;

    /** The good potions a fridge can make. Slow Falling, Night Vision and Invisibility are deliberately left out. */
    private static final List<Holder<Potion>> FRIDGE_POTIONS = List.of(
            Potions.SWIFTNESS, Potions.STRENGTH, Potions.HEALING, Potions.REGENERATION, Potions.LEAPING,
            Potions.FIRE_RESISTANCE, Potions.WATER_BREATHING, Potions.TURTLE_MASTER, Potions.LUCK);

    private ApplianceTransforms() {
    }

    /** Whether the item is a bottle of plain water. */
    public static boolean isWaterBottle(ItemStack stack) {
        if (!stack.is(Items.POTION)) {
            return false;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.is(Potions.WATER);
    }

    /** What an item in an appliance of this kind turns into, or null if it does not. For a bucket this is the ice; the caller keeps the bucket. */
    @Nullable
    private static ItemStack result(ApplianceKind kind, ItemStack stack, RandomSource random) {
        if (kind == ApplianceKind.FREEZER && stack.is(Items.WATER_BUCKET)) {
            return new ItemStack(Items.ICE);
        }
        if (isWaterBottle(stack)) {
            Holder<Potion> potion = kind == ApplianceKind.FREEZER
                    ? Potions.FIRE_RESISTANCE
                    : FRIDGE_POTIONS.get(random.nextInt(FRIDGE_POTIONS.size()));
            return PotionContents.createItemStack(Items.POTION, potion);
        }
        return null;
    }

    /** Whether an item is one a freezer will take: food, bottles, potions and buckets of water. */
    public static boolean freezerAccepts(ItemStack stack) {
        return stack.has(DataComponents.FOOD) || stack.is(Items.GLASS_BOTTLE) || stack.is(Items.POTION)
                || stack.is(Items.WATER_BUCKET);
    }

    /**
     * Adds {@code ticks} of running time to every item in the appliance that can transform, and
     * transforms those that are due. Returns whether the appliance had anything to work on, so
     * only a working appliance hums ({@link ApplianceHumPacket}).
     */
    public static boolean advance(ServerLevel level, BlockEntity be, ApplianceKind kind, Container items, int ticks) {
        boolean changed = false;
        for (int slot = 0; slot < items.getContainerSize(); slot++) {
            ItemStack stack = items.getItem(slot);
            if (stack.isEmpty() || result(kind, stack, level.random) == null) {
                continue;
            }
            CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
            CompoundTag tag = data.copyTag();
            CompoundTag timer = tag.getCompound(TAG);
            int need = timer.getInt("need");
            if (need <= 0) {
                need = MIN_TICKS + level.random.nextInt(MAX_TICKS - MIN_TICKS + 1);
            }
            int done = timer.getInt("done") + ticks;
            if (done < need) {
                timer.putInt("need", need);
                timer.putInt("done", done);
                tag.put(TAG, timer);
                stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
                changed = true;
                continue;
            }
            ItemStack made = result(kind, stack, level.random);
            if (stack.is(Items.WATER_BUCKET)) {
                items.setItem(slot, new ItemStack(Items.BUCKET));
                put(level, be, items, made);
            } else {
                items.setItem(slot, made);
            }
            changed = true;
        }
        if (changed) {
            items.setChanged();
            be.setChanged();
        }
        return changed;
    }

    /** Puts a new stack in the first free slot (or onto a matching stack), else drops it in front of the appliance. */
    private static void put(ServerLevel level, BlockEntity be, Container items, ItemStack made) {
        for (int slot = 0; slot < items.getContainerSize() && !made.isEmpty(); slot++) {
            ItemStack there = items.getItem(slot);
            if (there.isEmpty()) {
                items.setItem(slot, made.split(made.getCount()));
            } else if (ItemStack.isSameItemSameComponents(there, made) && there.getCount() < there.getMaxStackSize()) {
                int moved = Math.min(made.getCount(), there.getMaxStackSize() - there.getCount());
                there.grow(moved);
                made.shrink(moved);
            }
        }
        if (!made.isEmpty()) {
            Containers.dropItemStack(level, be.getBlockPos().getX() + 0.5, be.getBlockPos().getY() + 1.0,
                    be.getBlockPos().getZ() + 0.5, made);
        }
    }
}
