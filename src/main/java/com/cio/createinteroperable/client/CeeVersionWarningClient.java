package com.cio.createinteroperable.client;

import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.CeeCanon;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Every item in the tab's Experimental section says when the installed Electro Energetics
 * is not the version CIO is made for ({@link CeeCanon}). Going by the section means new
 * experimental items get the line without doing anything.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class CeeVersionWarningClient {
    private CeeVersionWarningClient() {
    }

    @SubscribeEvent
    static void onItemTooltip(ItemTooltipEvent event) {
        Component warning = CeeCanon.warning();
        if (warning != null && !event.getToolTip().isEmpty()
                && CIOCreativeTab.isListed(CIOCreativeTab.Section.EXPERIMENTAL, event.getItemStack().getItem())) {
            event.getToolTip().add(1, warning);
        }
    }
}
