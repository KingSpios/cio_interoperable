package com.cio.createinteroperable.trafficsignal.client;

import com.cio.createinteroperable.trafficsignal.*;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** The signals' client side, added by {@link CIOSignals#register} on the client only. */
public final class CIOSignalsClient {
    private CIOSignalsClient() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(CIOSignalsClient::registerRenderers);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // Full-bright lenses and additive halo / god rays.
        TrafficSignalRenderer.init();
        event.registerBlockEntityRenderer(CIOSignals.CEE_TRAFFIC_SIGNAL_BE.get(), TrafficSignalRenderer::new);
        TrainSignalRenderer.init();
        event.registerBlockEntityRenderer(CIOSignals.CEE_FLARESLEY_SIGNAL_BE.get(), TrainSignalRenderer::new);
        event.registerBlockEntityRenderer(CIOSignals.CEE_SEARCHSLEY_SIGNAL_BE.get(), TrainSignalRenderer::new);
        event.registerBlockEntityRenderer(CIOSignals.CEE_TOPSLEY_SIGNAL_BE.get(), TrainSignalRenderer::new);
        event.registerBlockEntityRenderer(CIOSignals.CEE_CROSSINGSLEY_SIGNAL_BE.get(), TrainSignalRenderer::new);
    }
}
