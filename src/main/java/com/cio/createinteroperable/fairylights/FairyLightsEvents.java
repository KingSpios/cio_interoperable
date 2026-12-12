package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** A player joining a level learns which Fairy Lights strings there have power ({@link FairyLightsPower#sendAll}). */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class FairyLightsEvents {
    private FairyLightsEvents() {
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (Mods.FAIRY_LIGHTS.present() && event.getEntity() instanceof ServerPlayer player) {
            FairyLightsPower.sendAll(player);
        }
    }

    @SubscribeEvent
    static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (Mods.FAIRY_LIGHTS.present() && event.getEntity() instanceof ServerPlayer player) {
            FairyLightsPower.sendAll(player);
        }
    }
}
