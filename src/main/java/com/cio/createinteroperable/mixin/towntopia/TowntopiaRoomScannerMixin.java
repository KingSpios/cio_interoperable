package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The room scan's registered-door set (entry door and double-door leaves) includes tall doors. */
@Mixin(targets = "com.alex.test.village.building.RoomScanner", remap = false)
public abstract class TowntopiaRoomScannerMixin {

    @Inject(method = "isDoorway(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$tallDoorway(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(true);
        }
    }
}
