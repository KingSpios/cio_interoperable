package com.cio.createinteroperable.modules.client;

import com.cio.createinteroperable.compat.client.PnwHiddenWires;
import net.neoforged.neoforge.common.NeoForge;

/** Client half of {@link PantographsAndWiresModule}: hides the mirrored CEE wires PnW already draws. */
public final class PantographsAndWiresModuleClient {
    private PantographsAndWiresModuleClient() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.register(PnwHiddenWires.class);
    }
}
