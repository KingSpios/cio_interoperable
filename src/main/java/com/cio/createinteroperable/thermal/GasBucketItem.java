package com.cio.createinteroperable.thermal;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

/**
 * A bucket of steam, hot air or cold air. The gases have no world block, so emptying one into the air just lets it
 * go (a puff); what it is for is filling and draining tanks: Create's Creative Fluid Tank takes it as an endless
 * source like any bucket (the fluid capability is registered in {@code CIOCapabilities}).
 */
public class GasBucketItem extends BucketItem {
    public GasBucketItem(Fluid content, Properties properties) {
        super(content, properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level instanceof ServerLevel serverLevel) {
            Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(1.2));
            serverLevel.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 8, 0.25, 0.2, 0.25, 0.02);
            level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4f, 1.4f);
        }
        return InteractionResultHolder.sidedSuccess(getEmptySuccessItem(stack, player), level.isClientSide);
    }
}
