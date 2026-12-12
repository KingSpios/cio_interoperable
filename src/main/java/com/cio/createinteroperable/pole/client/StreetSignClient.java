package com.cio.createinteroperable.pole.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Opens the street sign screen. Called from the common pole block only on the
 * client, through this class so the block itself never references a client type
 * (see the cio-context skill's dedicated-server note).
 */
public final class StreetSignClient {
    private StreetSignClient() {
    }

    public static void openEditor(BlockPos pos, Direction side, String text) {
        Minecraft.getInstance().setScreen(new StreetSignScreen(pos, side, text));
    }
}
