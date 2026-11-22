package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.generation.GeneratorBalance;
import com.george_vi.electroenergetics.config.CEEConfigs;
import org.patryk3211.powergrid.kinetics.generator.clutch.GeneratorClutchBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Generator Balance, Power Grid half (mode MATCH_CEE, "Auto Match: CEE"): the generator clutch drives its rotor with
 * {@code torqueForStress x stress x pi / 30} (read from PG 8648636's {@code sourceForce}), which is what sets its
 * W per SU. In {@code sourceForce} only, so PG's motors, servos and the clutch's motor mode keep the real config value,
 * the {@code torqueForStress()} call is replaced by the one that gives PG the W per SU CEE has under its own
 * {@code rotorStressMultiplier} ({@link GeneratorBalance#pgTorqueForStress}). Nothing is written to PG's config.
 */
@Mixin(GeneratorClutchBlockEntity.class)
public abstract class PgClutchBalanceMixin {
    @Redirect(method = "sourceForce",
            at = @At(value = "INVOKE",
                    target = "Lorg/patryk3211/powergrid/kinetics/generator/clutch/GeneratorClutchBlockEntity;torqueForStress()F"))
    private float createinteroperable$torqueForStress(GeneratorClutchBlockEntity self) {
        float configured = self.torqueForStress();
        if (GeneratorBalance.mode() != GeneratorBalance.Mode.MATCH_CEE) {
            return configured; // the other mod's config is only touched when the mode needs it
        }
        return GeneratorBalance.pgTorqueForStress(configured, CEEConfigs.server().rotorValues.rotorStressMultiplier.getF());
    }
}
