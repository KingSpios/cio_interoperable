package com.cio.createinteroperable.mixin.powergrid;

import com.cio.createinteroperable.pole.UtilityPoleBlock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Power Grid's wires and cords are entities whose pick boxes hug the line, so
 * ones hung on a Utility Pole BASE's nubs sit right over its little power
 * lever and take every click meant for it (an empty-hand click on a wire does
 * nothing). Here an empty-hand click on any PG wire or cord looks past it
 * &mdash; the player's view ray against blocks only &mdash; and if that lands
 * on an open junction box's middle, flips the lever instead
 * ({@link UtilityPoleBlock#flipLever}). Runs on both sides like the click
 * itself; anything else falls through to PG unchanged. All PG wire kinds
 * ({@code BlockWireEntity}, {@code HangingWireEntity}, {@code CordEntity})
 * reach {@code BaseWireEntity#interact} with an empty hand.
 */
@Mixin(targets = "org.patryk3211.powergrid.electricity.wire.BaseWireEntity")
public abstract class WireEntityLeverMixin {
    @Inject(method = "interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"), cancellable = true)
    private void createinteroperable$leverBehindWire(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
            return;
        }
        Level level = ((Entity) (Object) this).level();
        HitResult behind = player.pick(player.blockInteractionRange(), 1f, false);
        if (behind instanceof BlockHitResult block && behind.getType() == HitResult.Type.BLOCK
                && UtilityPoleBlock.flipLever(level, block.getBlockPos(), level.getBlockState(block.getBlockPos()), block.getLocation())) {
            cir.setReturnValue(InteractionResult.sidedSuccess(level.isClientSide));
        }
    }
}
