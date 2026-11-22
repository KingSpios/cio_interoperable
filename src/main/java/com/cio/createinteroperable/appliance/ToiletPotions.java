package com.cio.createinteroperable.appliance;

import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.List;

/**
 * What a glass bottle filled from a toilet holds: not clean water but a random
 * Potion of Poison, Weakness or Oozing. One rule for every toilet CIO supports
 * (Urban Decor's, Refurbished Furniture's); each toilet charges its own cistern
 * for the bottle and then calls {@link #give}.
 */
public final class ToiletPotions {
    private static final List<Holder<Potion>> FOUL = List.of(Potions.POISON, Potions.WEAKNESS, Potions.OOZING);

    private ToiletPotions() {
    }

    public static ItemStack random(RandomSource random) {
        return PotionContents.createItemStack(Items.POTION, FOUL.get(random.nextInt(FOUL.size())));
    }

    /** Swaps the empty bottle in {@code hand} (one of them, not in creative) for a foul potion. */
    public static void give(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, random(player.getRandom())));
    }
}
