package com.cio.createinteroperable.modules.client;

import com.cio.createinteroperable.mts.client.MtsAaClient;
import net.neoforged.neoforge.common.NeoForge;

/** Client half of {@link ImmersiveVehiclesModule}: the AA Spotlight's look-at "Missing power" label. */
public final class ImmersiveVehiclesModuleClient {
    private ImmersiveVehiclesModuleClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.register(MtsAaClient.class);
    }
}
