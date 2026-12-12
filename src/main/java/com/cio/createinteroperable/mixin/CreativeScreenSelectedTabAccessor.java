package com.cio.createinteroperable.mixin;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The creative screen's (static) selected tab, for {@link CreativeItemPickerMenuMixin}. */
@Mixin(CreativeModeInventoryScreen.class)
public interface CreativeScreenSelectedTabAccessor {
    @Accessor("selectedTab")
    static CreativeModeTab cio$selectedTab() {
        throw new AssertionError();
    }
}
