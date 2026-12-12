package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.building.KitchenBuilding;
import com.cio.createinteroperable.compat.TowntopiaStoves;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A powered Refurbished stove counts as a furnace when TownTopia scans a kitchen. */
@Mixin(value = KitchenBuilding.class, remap = false)
public abstract class TowntopiaKitchenStoveMixin {

    @Inject(method = "heatSourceOf(Lnet/minecraft/world/level/block/state/BlockState;)Lcom/alex/test/village/building/KitchenBuilding$HeatSource;",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$stoveAsFurnace(BlockState state, CallbackInfoReturnable<KitchenBuilding.HeatSource> cir) {
        if (TowntopiaStoves.isPoweredStove(state)) {
            cir.setReturnValue(KitchenBuilding.HeatSource.FURNACE);
        }
    }
}
