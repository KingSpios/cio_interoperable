package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.TowntopiaSeats;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TownTopia's seat entity ({@code ChairSeatEntity}) on a Refurbished chair or sofa:
 * <ul>
 *   <li>{@code tick} discards the seat when the block under it is not one of TownTopia's chairs, so that check also
 *       accepts the Refurbished seat (the dismount code keeps its own check and falls back to a safe spot);</li>
 *   <li>the rider's position and facing come from {@link TowntopiaSeats}.</li>
 * </ul>
 */
@Mixin(targets = "com.alex.test.entity.ChairSeatEntity", remap = false)
public abstract class TowntopiaSeatEntityMixin {

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
        target = "Lcom/alex/test/entity/ChairSeatEntity;isSeatBlock(Lnet/minecraft/world/level/block/state/BlockState;)Z"), require = 0)
    private boolean cio$refurbishedIsSeat(BlockState state, Operation<Boolean> original) {
        return original.call(state) || TowntopiaSeats.seatable(state);
    }

    @Inject(method = "getPassengerRidingPosition(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/Vec3;",
        at = @At("RETURN"), cancellable = true, require = 0)
    private void cio$refurbishedRiderPos(Entity passenger, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        BlockPos pos = BlockPos.containing(self.getX(), self.getY(), self.getZ());
        BlockState state = self.level().getBlockState(pos);
        if (passenger instanceof LivingEntity && TowntopiaSeats.seatable(state)) {
            Vec3 attachment = cir.getReturnValue().subtract(self.position());
            cir.setReturnValue(TowntopiaSeats.riderPos(pos, state, TowntopiaSeats.isChild(passenger)).add(attachment));
        }
    }

    @Inject(method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
        at = @At("TAIL"), require = 0)
    private void cio$refurbishedRiderYaw(Entity passenger, Entity.MoveFunction callback, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        BlockState state = self.level().getBlockState(BlockPos.containing(self.getX(), self.getY(), self.getZ()));
        if (passenger instanceof LivingEntity living && TowntopiaSeats.seatable(state)) {
            float yaw = TowntopiaSeats.front(state).toYRot();
            living.setYBodyRot(yaw);
            living.yBodyRotO = yaw;
            float head = Mth.clamp(Mth.wrapDegrees(living.getYHeadRot() - yaw), -75.0F, 75.0F);
            living.setYHeadRot(yaw + head);
            living.setYRot(yaw + head);
        }
    }
}
