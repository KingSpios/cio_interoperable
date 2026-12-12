package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.TowntopiaSeats;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Refurbished chairs and sofas count as furniture in a room's floor space, like TownTopia's chairs. */
@Mixin(targets = "com.alex.test.village.building.BuildingSpace", remap = false)
public abstract class TowntopiaSeatSpaceMixin {

    @Inject(method = "isFurniture(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$seatIsFurniture(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaSeats.isSeat(state)) {
            cir.setReturnValue(true);
        }
    }
}
