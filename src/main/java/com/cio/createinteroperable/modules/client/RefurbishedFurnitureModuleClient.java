package com.cio.createinteroperable.modules.client;

import com.cio.createinteroperable.grid.client.CrayfishClient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client half of {@link RefurbishedFurnitureModule}. */
public final class RefurbishedFurnitureModuleClient {
    private RefurbishedFurnitureModuleClient() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class, CrayfishClient::registerApplianceNodeRenderers);
    }
}
