package com.cio.createinteroperable.powerkit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Client-only hook so common code can open {@link PowerKitPanelScreen} (see TelephoneClient for why). */
public class PowerKitClient {
    public static void openPanel(BlockPos pos) {
        Minecraft.getInstance().setScreen(new PowerKitPanelScreen(pos));
    }
}
