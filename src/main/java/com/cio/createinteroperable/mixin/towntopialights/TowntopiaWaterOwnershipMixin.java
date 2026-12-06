package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.tokens.VillageTokenBinding;
import com.cio.createinteroperable.compat.TowntopiaWater;
import com.cio.createinteroperable.towntopia.TowntopiaThirst;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TownTopia lets a villager use an item it did not make only if it is player gear, farm supply or edible food; a water
 * bottle is none of these (it has no food value), so a villager could not take one from storage or carry one, and a
 * bottle shown in its hand while it drinks counted as "disallowed equipment" and was dropped on the floor. While thirst
 * is on, an ordinary water bottle is usable.
 */
@Mixin(targets = "com.alex.test.village.tokens.VillageItemOwnership", remap = false)
public abstract class TowntopiaWaterOwnershipMixin {

    @Inject(method = "mayUse(Lnet/minecraft/world/item/ItemStack;Lcom/alex/test/village/tokens/VillageTokenBinding;)Z",
        at = @At("RETURN"), cancellable = true, require = 0)
    private static void cio$waterBottles(ItemStack stack, VillageTokenBinding owner, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && owner != null && TowntopiaThirst.enabled() && TowntopiaWater.isWaterBottle(stack)
            && !VillageTokenBinding.isBound(stack)) {
            cir.setReturnValue(true);
        }
    }
}
