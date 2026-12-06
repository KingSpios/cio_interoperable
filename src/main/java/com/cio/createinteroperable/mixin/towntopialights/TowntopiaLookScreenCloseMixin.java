package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Closing the mayor screen hands TownTopia's theme state back to the client's own setting. */
@Mixin(AbstractContainerScreen.class)
public abstract class TowntopiaLookScreenCloseMixin {

    @Inject(method = "removed", at = @At("HEAD"), require = 0)
    private void cio$endVillageLook(CallbackInfo ci) {
        if (this.getClass().getName().equals("com.alex.test.ui.screen.mayor.MayorStatsScreen")) {
            VillageLookClient.endScreen();
        }
    }
}
