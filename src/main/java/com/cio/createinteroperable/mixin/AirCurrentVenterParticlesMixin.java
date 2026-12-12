package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.thermal.aircon.AirconVenterBlockEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Create's air current spawns its air-flow particle on the client in {@code tick} (Create 6.0.10, checked with javap: one
 * {@code Level.addParticle} call, before the entity push). For an Aircon venter that one call is thinned or dropped by
 * its zone thermostat's EFFECTS setting ({@link AirconVenterBlockEntity#airFlowParticleShare}); the push and every other
 * fan are untouched.
 */
@Mixin(AirCurrent.class)
public abstract class AirCurrentVenterParticlesMixin {
    @Shadow
    @Final
    public IAirCurrentSource source;

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void cio$venterParticleShare(Level level, ParticleOptions particle, double x, double y, double z,
                                         double dx, double dy, double dz, Operation<Void> original) {
        if (source instanceof AirconVenterBlockEntity venter) {
            float share = venter.airFlowParticleShare();
            if (share <= 0f || (share < 1f && level.random.nextFloat() >= share)) {
                return;
            }
        }
        original.call(level, particle, x, y, z, dx, dy, dz);
    }
}
