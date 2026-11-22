package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.ui.client.CreativeTabBanners;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lays CIO's creative tab out in banner sections before the grid scrolls, and
 * remembers the top row for the banners. See {@link CreativeTabBanners}.
 */
@Mixin(CreativeModeInventoryScreen.ItemPickerMenu.class)
public abstract class CreativeItemPickerMenuMixin {
    @Shadow
    protected abstract int getRowIndexForScroll(float scrollOffs);

    @Inject(method = "scrollTo", at = @At("HEAD"))
    private void cio$layOutSections(float pos, CallbackInfo ci) {
        boolean cioTab = CreativeScreenSelectedTabAccessor.cio$selectedTab() == CIOCreativeTab.TAB.get();
        CreativeTabBanners.beforeScroll(cioTab, ((CreativeModeInventoryScreen.ItemPickerMenu) (Object) this).items);
        if (CreativeTabBanners.active()) {
            CreativeTabBanners.scrolledTo(getRowIndexForScroll(pos));
        }
    }
}
