package com.cio.createinteroperable.urbandecor;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;

/**
 * What every cleansing fixture does to a player (toilets, showers, bathtubs, Urban Decor's
 * and Refurbished Furniture's alike): remove the effects, and only when something was
 * really removed, show green sparkles round the player and play a soft, positive chime.
 */
public final class UrbanCleansing {
    private UrbanCleansing() {
    }

    /** Removes every harmful effect; true if there was one. Server side. */
    public static boolean removeHarmful(Player player) {
        boolean removed = false;
        for (MobEffectInstance effect : new ArrayList<>(player.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                removed |= player.removeEffect(effect.getEffect());
            }
        }
        if (removed) {
            feedback(player);
        }
        return removed;
    }

    /** Removes Poison and the Hunger of food poisoning; true if either was there. Server side. */
    public static boolean curePoison(Player player) {
        boolean removed = player.removeEffect(MobEffects.POISON);
        removed |= player.removeEffect(MobEffects.HUNGER);
        if (removed) {
            feedback(player);
        }
        return removed;
    }

    /** Green sparkles and a chime at the player. */
    public static void feedback(Player player) {
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0, player.getZ(),
                    12, 0.35, 0.6, 0.35, 0.0);
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.3F, 1.5F);
        }
    }
}
