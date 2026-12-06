package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.client.VillagerTheme;
import com.cio.createinteroperable.towntopia.VillageLook;
import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The one place TownTopia asks which skin set to draw with ({@code drawnFrom}). While a villager with a village look is
 * drawn, the answer is the look's set (with the look's change for the skin being resolved). A set forced by the mayor
 * screen's previews still wins.
 */
@Mixin(targets = "com.alex.test.client.VillagerTheme", remap = false)
public abstract class TowntopiaLookThemeMixin {

    @Shadow
    private static VillagerTheme forced;

    @Inject(method = "drawnFrom", at = @At("HEAD"), cancellable = true, require = 0)
    private static void cio$villageSet(VillagerTheme[] from, CallbackInfoReturnable<VillagerTheme> cir) {
        VillageLook look = VillageLookClient.entityLook();
        if (look == null || forced != null) {
            return;
        }
        VillagerTheme set = VillageLookClient.effective(look);
        if (set != null) {
            cir.setReturnValue(set);
        }
    }
}
