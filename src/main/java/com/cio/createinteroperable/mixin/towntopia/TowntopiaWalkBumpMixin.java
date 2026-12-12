package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A walker that bumps into a tall door treats it as a doorway (stop and re-plan), as for a vanilla door. Otherwise
 * TownTopia "learned" the step as impassable ({@code markStepFailed}, 10 minutes), every route home failed ("No path
 * to goal") and the resident gave up their bed ("no bed could be claimed ... sleeping outside", 0.1.373 playtest).
 */
@Mixin(targets = "com.alex.test.village.FollowWalk$Bump", remap = false)
public abstract class TowntopiaWalkBumpMixin {

    @Shadow
    @Final
    private BlockState state;

    @Inject(method = "doorway()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$tallDoorway(CallbackInfoReturnable<Boolean> cir) {
        if (TowntopiaDoors.isDoor(this.state)) {
            cir.setReturnValue(true);
        }
    }
}
