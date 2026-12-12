package com.cio.createinteroperable.mixin.crayfish;

import com.cio.createinteroperable.appliance.ToiletPotions;
import com.mrcrayfish.furniture.refurbished.blockentity.ToiletBlockEntity;
import com.mrcrayfish.furniture.refurbished.blockentity.fluid.FluidContainer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An empty glass bottle used on a Refurbished Furniture toilet with water in its
 * tank comes back as a random foul potion (see {@link ToiletPotions}), not a bottle
 * of water; the bottle's worth of water leaves the tank as before. Applied only
 * with Refurbished Furniture installed.
 */
@Mixin(value = ToiletBlockEntity.class, remap = false)
public abstract class CrayfishToiletBottleMixin {

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true, remap = false)
    private void cio$foulBottle(Player player, InteractionHand hand, BlockHitResult hit,
                                CallbackInfoReturnable<ItemInteractionResult> cir) {
        ToiletBlockEntity toilet = (ToiletBlockEntity) (Object) this;
        Level level = toilet.getLevel();
        if (level == null || !player.getItemInHand(hand).is(Items.GLASS_BOTTLE)) {
            return;
        }
        FluidContainer tank = toilet.getFluidContainer();
        if (tank.getStoredFluid() != Fluids.WATER || tank.getStoredAmount() < FluidContainer.BOTTLE_CAPACITY) {
            return;
        }
        if (!level.isClientSide) {
            tank.pull(FluidContainer.BOTTLE_CAPACITY, false);
            tank.sync(toilet);
            level.playSound(null, toilet.getBlockPos(), SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            ToiletPotions.give(player, hand);
        }
        cir.setReturnValue(ItemInteractionResult.sidedSuccess(level.isClientSide));
    }
}
