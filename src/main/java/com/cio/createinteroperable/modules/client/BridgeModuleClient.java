package com.cio.createinteroperable.modules.client;

import com.cio.createinteroperable.bridge.client.InteroperableDoubleCouplerRenderer;
import com.cio.createinteroperable.bridge.client.MiniGridCouplerRenderer;
import com.cio.createinteroperable.telephone.client.TelephoneRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import com.cio.createinteroperable.modules.BridgeModule;

/** Client half of {@link BridgeModule}. */
public final class BridgeModuleClient {
    private BridgeModuleClient() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class, BridgeModuleClient::registerRenderers);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // Animated gauge needles. init() eagerly registers PartialModels before
        // Flywheel bakes its set; the renderer is typed on a PG/CEE-rooted
        // BlockEntity, so even init() may only run with both mods present (a
        // real NoClassDefFoundError on a PG-absent install, back when it ran
        // unconditionally). The single Coupler is disabled (BRIDGE_EXTRAS).
        InteroperableDoubleCouplerRenderer.init();
        event.registerBlockEntityRenderer(BridgeModule.DOUBLE_COUPLER_BE.get(), InteroperableDoubleCouplerRenderer::new);
        MiniGridCouplerRenderer.init();
        event.registerBlockEntityRenderer(BridgeModule.MINI_GRID_COUPLER_BE.get(), MiniGridCouplerRenderer::new);
        event.registerBlockEntityRenderer(BridgeModule.TELEPHONE_BE.get(), TelephoneRenderer::new);
        // The CEE Rectifier's knob, button and visor, on the Coupling Rectifier (same case).
        event.registerBlockEntityRenderer(BridgeModule.COUPLING_RECTIFIER_BE.get(),
                com.cio.createinteroperable.inverter.cee.client.CeeRectifierRenderer::new);
    }
}
