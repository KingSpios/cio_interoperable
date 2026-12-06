package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.ui.MayorStatsMenu;
import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opening the mayor screen points TownTopia's theme tab at that mayor's village (see {@link VillageLookClient}). */
@Mixin(targets = "com.alex.test.ui.screen.mayor.MayorStatsScreen", remap = false)
public abstract class TowntopiaLookMayorScreenMixin {

    @Inject(method = "init", at = @At("HEAD"), require = 0)
    private void cio$beginVillageLook(CallbackInfo ci) {
        if ((Object) this instanceof AbstractContainerScreen<?> screen && screen.getMenu() instanceof MayorStatsMenu menu) {
            VillageLookClient.beginScreen(menu.mayorId());
        }
    }
}
