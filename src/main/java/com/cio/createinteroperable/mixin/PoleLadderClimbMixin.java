package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.pole.UtilityPolePinLadders;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A Utility Pole's pin ladder climbs like scaffolding all round the pole
 * ({@link UtilityPolePinLadders#inRing}): the player counts as climbing there, and
 * stays put unless sneaking (the reverse of a ladder, which slides down unless sneaking).
 * Sneaking also cancels the climb-up vanilla gives anyone touching a wall while climbing:
 * a player on the ladder leans on the pole, so without that they'd only crouch in place.
 */
@Mixin(LivingEntity.class)
public abstract class PoleLadderClimbMixin {
    @Inject(method = "onClimbable", at = @At("HEAD"), cancellable = true)
    private void cio$climbPinLadder(CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (UtilityPolePinLadders.inRing(self.level(), self)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "handleOnClimbable", at = @At("RETURN"), cancellable = true)
    private void cio$holdOnPinLadder(Vec3 deltaMovement, CallbackInfoReturnable<Vec3> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (UtilityPolePinLadders.inRing(self.level(), self)) {
            Vec3 movement = cir.getReturnValue();
            double y = self.isShiftKeyDown() ? Math.max(deltaMovement.y, -0.15) : Math.max(deltaMovement.y, 0);
            cir.setReturnValue(new Vec3(movement.x, y, movement.z));
        }
    }

    /** Sneaking in the ring: set the downward speed before the tick's movement, so nothing later can cancel it. */
    @Inject(method = "travel", at = @At("HEAD"))
    private void cio$startDescent(Vec3 travel, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.isShiftKeyDown() && UtilityPolePinLadders.inRing(self.level(), self)) {
            Vec3 now = self.getDeltaMovement();
            if (now.y > -0.15) {
                self.setDeltaMovement(now.x, -0.15, now.z);
            }
        }
    }

    @Inject(method = "handleRelativeFrictionAndCalculateMovement", at = @At("RETURN"), cancellable = true)
    private void cio$descendPinLadder(Vec3 travel, float friction, CallbackInfoReturnable<Vec3> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.isShiftKeyDown() && UtilityPolePinLadders.inRing(self.level(), self)) {
            Vec3 movement = cir.getReturnValue();
            cir.setReturnValue(new Vec3(movement.x, Math.min(movement.y, -0.15), movement.z));
        }
    }
}
