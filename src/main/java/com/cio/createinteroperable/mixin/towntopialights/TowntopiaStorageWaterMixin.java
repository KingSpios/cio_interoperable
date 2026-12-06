package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.TowntopiaWater;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A storage lookup matches stacks by item only, so asking for a water bottle would take any potion out of a chest.
 * While a water bottle is the wanted stack, only a water bottle matches.
 */
@Mixin(targets = "com.alex.test.village.building.StorageBuilding", remap = false)
public abstract class TowntopiaStorageWaterMixin {

    @Inject(method = "matchesWanted(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
        at = @At("RETURN"), cancellable = true, require = 0)
    private void cio$waterOnly(ServerLevel level, ItemStack stack, ItemStack wanted, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && TowntopiaWater.isWaterBottle(wanted) && !TowntopiaWater.isWaterBottle(stack)) {
            cir.setReturnValue(false);
        }
    }
}
