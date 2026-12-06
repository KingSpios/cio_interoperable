package com.cio.createinteroperable.modules;

import com.cio.createinteroperable.computer.ccee.CceeRatedVoltageTooltips;
import com.cio.createinteroperable.goggles.client.RadioGogglesClient;
import com.cio.createinteroperable.telephone.ccee.CommsRelayClient;
import com.cio.createinteroperable.telephone.ccee.CommsRelayRenderer;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingKnobClient;
import com.cio.createinteroperable.radio.bling.ccee.RadioBlingRenderer;
import com.cio.createinteroperable.telephone.ccee.RadioKnobClient;
import com.cio.createinteroperable.telephone.ccee.RadioTelephoneRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Client half of {@link ComputerModule}: the Radio Telephone's and the Exchange's renderers and knobs, Radio Goggles' rings,
 * and the addon items' rated voltage line under a grid standard ({@link CceeRatedVoltageTooltips}).
 */
final class ComputerModuleClient {

    private ComputerModuleClient() {
    }

    static void register(IEventBus modEventBus) {
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class, ComputerModuleClient::registerRenderers);
        RadioKnobClient.register();
        RadioBlingKnobClient.register();
        CommsRelayClient.register();
        RadioGogglesClient.register(modEventBus);
        modEventBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(CceeRatedVoltageTooltips::register));
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // init() registers the frequency pointer's PartialModel before Flywheel bakes.
        RadioTelephoneRenderer.init();
        event.registerBlockEntityRenderer(ComputerModule.RADIO_TELEPHONE_BE.get(), RadioTelephoneRenderer::new);
        RadioBlingRenderer.init();
        event.registerBlockEntityRenderer(ComputerModule.RADIO_BLING_BE.get(), RadioBlingRenderer::new);
        CommsRelayRenderer.init();
        event.registerBlockEntityRenderer(ComputerModule.COMMS_RELAY_BE.get(), CommsRelayRenderer::new);
    }
}
