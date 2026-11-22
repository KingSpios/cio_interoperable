package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.generation.GeneratorBalance;
import com.george_vi.electroenergetics.content.rotor.AlternatorRotorBlockEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.createmod.catnip.config.ConfigBase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.collections.ModdedConfigs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Generator Balance, CEE half (mode MATCH_CPG, "Auto Match: CPG"): an alternator rotor's shaft stress is
 * {@code (magnets + 0.125) x rotorPowerMultiplier x rotorStressMultiplier} (read from CEE 8345582's
 * {@code calculateStressApplied}); the second {@code getF} call there is {@code rotorStressMultiplier}. The mixin
 * swaps it for the value that gives CEE the W per SU Power Grid has under its own {@code torqueForStress}
 * ({@link GeneratorBalance#ceeStressMultiplier}). Nothing is written to CEE's config.
 *
 * <p>Restart-only: the mode is fixed when the world / server starts ({@link GeneratorBalance#activate}), so every rotor
 * reports one stress from load on and the shaft network's cached value never goes stale. (Until 0.1.408 a lazyTick hook
 * re-told running networks after a live change; removed with the live toggle.)
 */
@Mixin(AlternatorRotorBlockEntity.class)
public abstract class CeeRotorBalanceMixin extends KineticBlockEntity {
    private CeeRotorBalanceMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @WrapOperation(method = "calculateStressApplied",
            at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/config/ConfigBase$ConfigFloat;getF()F", ordinal = 1))
    private float createinteroperable$stressMultiplier(ConfigBase.ConfigFloat instance, Operation<Float> original) {
        float configured = original.call(instance);
        if (GeneratorBalance.mode() != GeneratorBalance.Mode.MATCH_CPG) {
            return configured; // the other mod's config is only touched when the mode needs it
        }
        return GeneratorBalance.ceeStressMultiplier(configured, ModdedConfigs.server().kinetics.torqueForStress.getF());
    }

}
