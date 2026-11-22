package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerBrain;
import com.cio.createinteroperable.towntopia.LightSwitchActivity;
import com.cio.createinteroperable.towntopia.TowntopiaLights;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Villager brain hooks for the house lights (see {@link TowntopiaLights}):
 * <ul>
 *   <li>start of each brain tick: arriving home / home checks;</li>
 *   <li>head of {@code switchTo}: about to leave for work or an outing, the lights-off round runs first (the
 *       brain switches to it instead, and it hands the original activity back when done).</li>
 * </ul>
 */
@Mixin(value = VillagerBrain.class, remap = false)
public abstract class VillagerBrainLightsMixin {

    @Shadow
    @Final
    private VillagerModel model;

    @Shadow
    private Activity current;

    @Shadow
    private void switchTo(Activity next, Activity.Context ctx) {
        throw new AssertionError("mixin");
    }

    /**
     * HEAD, not TAIL: {@code tick} has 12 returns inside a try/finally and TAIL only hooks the last one, which the
     * normal path never reaches (0.1.370-0.1.374 never ran this). A force set here is picked up later this tick.
     */
    @Inject(method = "tick(Lcom/alex/test/village/VillageManager;Lnet/minecraft/server/level/ServerLevel;)V",
        at = @At("HEAD"), require = 0)
    private void cio$houseLights(VillageManager mgr, ServerLevel level, CallbackInfo ci) {
        TowntopiaLights.tick((VillagerBrain) (Object) this, this.model, mgr, level);
    }

    /**
     * TownTopia's evening schedule ({@code eveningOverride}, called from {@code checkOverrides} right after a forced
     * activity is switched in) replaces anything that isn't the scheduled step with {@code evening_home} / {@code sleep}
     * in the same tick: 0.1.375 log "-> LIGHTS" then "-> evening_home" at the same millisecond, every second. It still
     * runs (it keeps the schedule in sync); its answer is dropped while the lights round is on. The danger overrides
     * (attacked, monster, raid shelter) come earlier in {@code checkOverrides} and still win.
     */
    @WrapOperation(method = "checkOverrides", at = @At(value = "INVOKE",
        target = "Lcom/alex/test/village/brain/VillagerBrain;eveningOverride(Lcom/alex/test/village/brain/Activity$Context;)Lcom/alex/test/village/brain/Activity;"),
        require = 0)
    private Activity cio$letLightsFinish(VillagerBrain brain, Activity.Context ctx, Operation<Activity> original) {
        Activity step = original.call(brain, ctx);
        return this.current instanceof LightSwitchActivity ? null : step;
    }

    @Inject(method = "switchTo(Lcom/alex/test/village/brain/Activity;Lcom/alex/test/village/brain/Activity$Context;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$lightsOffFirst(Activity next, Activity.Context ctx, CallbackInfo ci) {
        Activity first = TowntopiaLights.beforeSwitch((VillagerBrain) (Object) this, this.model, next, ctx);
        if (first != null) {
            ci.cancel();
            this.switchTo(first, ctx);
        }
    }
}
