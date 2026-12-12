package com.cio.createinteroperable.mixin.adchimneys;

import com.cio.createinteroperable.thermal.steam.SteamSmokeMark;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Advanced Chimneys' base smoke particle: carries the {@link SteamSmokeMark}, and a marked (piped steam) particle
 * ignores the tint a painted chimney would give it ({@code tryColorizeWith}), so it stays white.
 */
@Mixin(targets = "com.endertech.minecraft.mods.adchimneys.particles.AbstractSmokeParticle$Instance", remap = false)
public abstract class AdChimneysSmokeTintMixin implements SteamSmokeMark {
    @Unique
    private boolean cio$steam;

    @Override
    public boolean cio$isSteam() {
        return cio$steam;
    }

    @Override
    public void cio$markSteam() {
        cio$steam = true;
    }

    @Inject(method = "tryColorizeWith", at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$keepSteamWhite(@Coerce Object color, CallbackInfo ci) {
        if (cio$steam) {
            ci.cancel();
        }
    }
}
