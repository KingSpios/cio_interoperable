package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.steam.SteamEngineNetwork;
import com.cio.createinteroperable.thermal.steam.SteamEnginePipeBlock;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.fluids.tank.BoilerData;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlockEntity;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Runs a Steam Engine mounted on a {@link SteamEnginePipeBlock} off the boilers
 * its pipe network reaches (see {@link SteamEngineNetwork}) instead of a tank
 * behind it. Create's own tick is kept whole: {@code getTank} / {@code isValid}
 * just stop it from bailing out, and the one boiler-efficiency call it makes is
 * swapped for the pipe-fed efficiency. Engines on a real tank are untouched.
 * <p>
 * {@code getTank} / {@code isValid} use {@code @WrapMethod}, not a HEAD
 * {@code @Inject}: Create: Encased puts its own cancellable HEAD inject on
 * {@code isValid} that always answers (only Create / Encased tanks are valid),
 * and it ran before ours, so pipe-mounted engines never ticked (0.1.145
 * playtest). A method wrapper sits outside every injection, so CIO answers for
 * pipe-mounted engines and leaves everything else to the original chain.
 * <p>
 * {@code getTank} also stores the boiler in Create's {@code source} field,
 * which the client uses to queue the engine's puff sound on its boiler.
 * The goggle readout is appended after Create's own engine tooltip (a plain
 * override replaced it in 0.1.147, hiding the engine's SU stats).
 */
@Mixin(SteamEngineBlockEntity.class)
public abstract class SteamEngineBlockEntityMixin {

    @Unique
    @Nullable
    private BlockPos createinteroperable$connector() {
        BlockEntity self = (BlockEntity) (Object) this;
        Level level = self.getLevel();
        return level == null ? null : SteamEnginePipeBlock.connectorBehind(level, self.getBlockPos(), self.getBlockState());
    }

    /** Goggles on a pipe-fed engine, after Create's own lines: boilers reached and the power it gets. */
    @Inject(method = "addToGoggleTooltip", require = 1, at = @At("RETURN"), cancellable = true)
    private void createinteroperable$pipeReadout(List<Component> tooltip, boolean isPlayerSneaking,
                                                 CallbackInfoReturnable<Boolean> cir) {
        BlockPos connector = createinteroperable$connector();
        if (connector == null) {
            return;
        }
        cir.setReturnValue(true);
        SteamEngineNetwork.Readout readout = SteamEngineNetwork.readout(((BlockEntity) (Object) this).getLevel(), connector);
        com.cio.createinteroperable.thermal.ThermalTooltip.title(tooltip, "thermal.pipe_fed_steam_engine");
        if (readout.outlets() == 0) {
            com.cio.createinteroperable.thermal.ThermalTooltip.problem(tooltip, "thermal.tip.engine.no_outlet");
            return;
        }
        float power = readout.efficiency();
        com.cio.createinteroperable.thermal.ThermalTooltip.line(tooltip, com.cio.createinteroperable.thermal.ThermalTooltip.WARM,
                power < 0.34f ? "thermal.tip.engine.weak" : power < 0.8f ? "thermal.tip.engine.steady" : "thermal.tip.engine.strong");
    }

    @WrapMethod(method = "getTank", require = 1)
    private FluidTankBlockEntity createinteroperable$tankThroughPipe(Operation<FluidTankBlockEntity> original) {
        BlockPos connector = createinteroperable$connector();
        if (connector == null) {
            return original.call();
        }
        FluidTankBlockEntity tank = SteamEngineNetwork.representativeTank(((BlockEntity) (Object) this).getLevel(), connector);
        SteamEngineBlockEntity self = (SteamEngineBlockEntity) (Object) this;
        if (self.source.get() != tank) {
            self.source = new WeakReference<>(tank);
        }
        return tank;
    }

    @WrapMethod(method = "isValid", require = 1)
    private boolean createinteroperable$validOnPipe(Operation<Boolean> original) {
        return createinteroperable$connector() != null || original.call();
    }

    @WrapOperation(method = "tick", require = 1, at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/fluids/tank/BoilerData;getEngineEfficiency(I)F"))
    private float createinteroperable$pipeEfficiency(BoilerData boiler, int boilerSize, Operation<Float> original) {
        BlockPos connector = createinteroperable$connector();
        if (connector == null) {
            return original.call(boiler, boilerSize);
        }
        BlockEntity self = (BlockEntity) (Object) this;
        return SteamEngineNetwork.engineEfficiency(self.getLevel(), self.getBlockPos(), connector);
    }
}
