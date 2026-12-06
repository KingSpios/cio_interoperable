package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.client.VillagerTheme;
import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * TownTopia's client config holds the theme and the skin changes the mayor screen's theme tab reads and writes. While
 * that screen is open for a village, the tab reads and writes that village's look instead (a village with no look yet
 * shows the client's own values until the first change).
 */
@Mixin(targets = "com.alex.test.ClientConfig", remap = false)
public abstract class TowntopiaLookConfigMixin {

    @Inject(method = "villagerTheme", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$readTheme(CallbackInfoReturnable<VillagerTheme> cir) {
        VillagerTheme set = VillageLookClient.screenTheme();
        if (set != null) {
            cir.setReturnValue(set);
        }
    }

    @Inject(method = "skinChanges", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$readChanges(CallbackInfoReturnable<List<? extends String>> cir) {
        List<String> lines = VillageLookClient.screenChanges();
        if (lines != null) {
            cir.setReturnValue(lines);
        }
    }

    @Inject(method = "setVillagerTheme", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$writeTheme(VillagerTheme set, CallbackInfo ci) {
        if (VillageLookClient.editTheme(set)) {
            ci.cancel();
        }
    }

    @Inject(method = "setSkinChange", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$writeChange(VillagerTheme inUse, String skin, VillagerTheme from, CallbackInfo ci) {
        if (VillageLookClient.editChange(inUse, skin, from)) {
            ci.cancel();
        }
    }

    @Inject(method = "clearSkinChanges", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$clearChanges(VillagerTheme inUse, CallbackInfo ci) {
        if (VillageLookClient.clearChanges(inUse)) {
            ci.cancel();
        }
    }
}
