package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Claims: a tall door counts as a door (the DOOR act), not as a used block. Dramatic Doors' tall doors are not in
 * {@code minecraft:doors}, so the tag check there missed them.
 */
@Mixin(targets = "com.alex.test.village.claims.ClaimLock", remap = false)
public abstract class TowntopiaClaimLockMixin {

    @Inject(method = "isDoor(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("HEAD"),
        cancellable = true, require = 0)
    private static void cio$tallDoor(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(state)) {
            cir.setReturnValue(true);
        }
    }
}
