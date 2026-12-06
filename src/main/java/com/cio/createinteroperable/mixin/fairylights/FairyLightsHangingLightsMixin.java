package com.cio.createinteroperable.mixin.fairylights;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.fairylights.FairyLightsString;
import com.cio.createinteroperable.fairylights.FairyLightsStrings;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Fairy Lights' hanging lights need power ({@link FairyLightsPower}), lamp by lamp.
 *
 * <p>The string keeps its own switch ({@code isOn}, flipped by a right-click). An electric lamp
 * lights only while the switch is on <b>and</b> the string is powered; a flame lantern (item tag
 * {@link FairyLightsPower#FLAMES}: Fairy Lights' candle and oil lanterns, which burn a real flame)
 * follows the switch alone and draws nothing. Lamp {@code i} is {@code pattern[i % size]}, the
 * order Fairy Lights lays them out in. The reads of {@code isOn} that light lamps are gated per
 * lamp: {@code onUpdate} (keeps lamp {@code lightUpdateIndex}'s light block fresh),
 * {@code updateFeature} (places each lamp's light block, in layout order) and the
 * {@code Light.power} call per lamp in {@code onAfterUpdateFeatures} (brightness; light blocks no
 * longer wanted go there too). When the power changes, {@code computeCatenary} lays the lamps out
 * again next tick. Server and client each run this; the client knows the power from the server.
 * Checked against Fairy Lights 1.2.3 (lucalabs) with javap.</p>
 */
@Mixin(targets = "de.lucalabs.fairylights.main.connection.HangingLightsConnection", remap = false)
public abstract class FairyLightsHangingLightsMixin {
    @Shadow
    private boolean isOn;
    @Shadow
    private List<ItemStack> pattern;
    @Shadow
    private int lightUpdateIndex;

    /** Whether electric lamps may light, as last applied; null before the first tick. */
    @Unique
    private Boolean cio$mayLight;
    @Unique
    private boolean cio$wasOn;
    /** Lamp counters: placing light blocks (layout order), powering lamps; and the last full counts. */
    @Unique
    private int cio$featureIndex, cio$powerIndex, cio$electricCounting, cio$flameCounting, cio$electric, cio$flames;

    @Unique
    private FairyLightsString cio$string() {
        return (FairyLightsString) (Object) this; // FairyLightsConnectionMixin adds it to the Connection superclass
    }

    @Unique
    private boolean cio$flame(int index) {
        List<ItemStack> lamps = pattern;
        return lamps != null && !lamps.isEmpty() && lamps.get(Math.floorMod(index, lamps.size())).is(FairyLightsPower.FLAMES);
    }

    /** Whether lamp {@code index} may light, given Fairy Lights' own answer {@code on}. */
    @Unique
    private boolean cio$lampMayLight(boolean on, int index) {
        return on && ((cio$mayLight != null && cio$mayLight) || cio$flame(index));
    }

    @ModifyExpressionValue(method = "onUpdate", remap = false,
            at = @At(value = "FIELD", target = "Lde/lucalabs/fairylights/main/connection/HangingLightsConnection;isOn:Z"))
    private boolean cio$refreshGate(boolean on) {
        return cio$lampMayLight(on, lightUpdateIndex);
    }

    @Inject(method = "onBeforeUpdateFeatures", at = @At("HEAD"), remap = false)
    private void cio$layoutFrom0(CallbackInfo ci) {
        cio$featureIndex = 0;
    }

    @ModifyExpressionValue(method = "updateFeature", remap = false,
            at = @At(value = "FIELD", target = "Lde/lucalabs/fairylights/main/connection/HangingLightsConnection;isOn:Z"))
    private boolean cio$lightBlockGate(boolean on) {
        return cio$lampMayLight(on, cio$featureIndex++);
    }

    @Inject(method = "onAfterUpdateFeatures", at = @At("HEAD"), remap = false)
    private void cio$countFrom0(CallbackInfo ci) {
        cio$powerIndex = 0;
        cio$electricCounting = 0;
        cio$flameCounting = 0;
    }

    @ModifyArg(method = "onAfterUpdateFeatures", index = 0, remap = false,
            at = @At(value = "INVOKE", target = "Lde/lucalabs/fairylights/main/feature/light/Light;power(ZZ)V", remap = false))
    private boolean cio$lampGate(boolean on) {
        int index = cio$powerIndex++;
        if (cio$flame(index)) {
            cio$flameCounting++;
        } else {
            cio$electricCounting++;
        }
        return cio$lampMayLight(on, index);
    }

    @Inject(method = "onAfterUpdateFeatures", at = @At("TAIL"), remap = false)
    private void cio$counted(CallbackInfo ci) {
        cio$electric = cio$electricCounting;
        cio$flames = cio$flameCounting;
    }

    /**
     * Once a tick: report the string to the grid sides (server), and has the power changed?
     * Then the lamps and light blocks follow next tick.
     */
    @Inject(method = "onUpdate", at = @At("HEAD"), remap = false)
    private void cio$watchPower(CallbackInfo ci) {
        FairyLightsString string = cio$string();
        if (FairyLightsPower.requirePower() && string.cio$level() != null && !string.cio$level().isClientSide) {
            FairyLightsStrings.report(string, cio$electric, cio$flames, isOn);
        }
        boolean mayLight = FairyLightsPower.mayLight(string.cio$level(), string.cio$id());
        if (cio$mayLight == null || cio$mayLight != mayLight) {
            cio$mayLight = mayLight;
            string.cio$relayLamps();
        }
    }

    @Inject(method = "interact", at = @At("HEAD"), remap = false)
    private void cio$rememberSwitch(Player player, Vec3 hit, @Coerce Object featureType, int feature, ItemStack heldStack, InteractionHand hand,
                                    CallbackInfoReturnable<Boolean> cir) {
        cio$wasOn = isOn;
    }

    /** Switched on with electric lamps and no power: say why they stay dark. */
    @Inject(method = "interact", at = @At("RETURN"), remap = false)
    private void cio$noPower(Player player, Vec3 hit, @Coerce Object featureType, int feature, ItemStack heldStack, InteractionHand hand,
                             CallbackInfoReturnable<Boolean> cir) {
        FairyLightsString string = cio$string();
        if (!cio$wasOn && isOn && cio$electric > 0 && !string.cio$level().isClientSide
                && !FairyLightsPower.mayLight(string.cio$level(), string.cio$id())) {
            player.displayClientMessage(Lang.component("fairy_lights.no_power"), true);
        }
    }
}
