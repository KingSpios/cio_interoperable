package com.cio.createinteroperable.mixin.adchimneys;

import com.cio.createinteroperable.thermal.steam.client.ChimneySteamClient;
import com.cio.createinteroperable.thermal.steam.SteamSmokeMark;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SpriteSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Advanced Chimneys' smoke particle picks its colour once, at the end of its constructor, from its colour settings
 * ({@code Smoke.pickColor}: the configured default colour when colouring is off). A particle made from one of
 * {@link ChimneySteamClient}'s white smokes is set back to pure white right after, and marked so a painted chimney
 * cannot tint it later ({@link AdChimneysSmokeTintMixin}).
 */
@Mixin(targets = "com.endertech.minecraft.mods.adchimneys.particles.ModernSmokeParticle$Instance", remap = false)
public abstract class AdChimneysSteamSmokeMixin {
    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void cio$whiteSteam(ClientLevel level, @Coerce Object wind, @Coerce Object smoke, @Coerce Object position,
                                @Coerce Object motion, float size, SpriteSet sprites, CallbackInfo ci) {
        if (smoke != null && ChimneySteamClient.WHITE.contains(smoke)) {
            ((Particle) (Object) this).setColor(1.0f, 1.0f, 1.0f);
            ((SteamSmokeMark) this).cio$markSteam();
        }
    }
}
