package com.cio.createinteroperable.mixin.powergrid;

import com.cio.createinteroperable.cpg.spectral.SpectralBulbWard;
import org.patryk3211.powergrid.electricity.light.fixture.AbstractLightFixtureBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link SpectralBulbWard} which PG fixtures hold a UV / IR Bulb, so their light can
 * be dimmed. {@code lightBulbChanged} runs whenever the bulb is set, swapped or
 * read from NBT (the Factory Light's override calls it before changing its
 * {@code POWER}); {@code initialize} catches fixtures loaded with their chunk,
 * whose NBT was read before they had a level.
 */
@Mixin(targets = "org.patryk3211.powergrid.electricity.light.fixture.AbstractLightFixtureBlockEntity")
public abstract class LightFixtureBulbMixin {
    @Inject(method = "lightBulbChanged()V", at = @At("HEAD"))
    private void createinteroperable$trackSpectralBulb(CallbackInfo ci) {
        SpectralBulbWard.fixtureChanged((AbstractLightFixtureBlockEntity) (Object) this);
    }

    @Inject(method = "initialize()V", at = @At("TAIL"))
    private void createinteroperable$trackSpectralBulbOnLoad(CallbackInfo ci) {
        SpectralBulbWard.fixtureChanged((AbstractLightFixtureBlockEntity) (Object) this);
    }
}
