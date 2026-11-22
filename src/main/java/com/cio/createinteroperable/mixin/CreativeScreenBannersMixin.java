package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.ui.client.CreativeTabBanners;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws CIO's section banners over the creative grid. See {@link CreativeTabBanners}. */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeScreenBannersMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void cio$renderBanners(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (CreativeScreenSelectedTabAccessor.cio$selectedTab() == CIOCreativeTab.TAB.get()) {
            CreativeTabBanners.render((CreativeModeInventoryScreen) (Object) this, graphics, mouseX, mouseY);
        }
    }
}
