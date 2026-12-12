package com.cio.createinteroperable.letterino.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;

/** Client-only entry point: opens a Letterino chain's screen. Called from the block only on the client. */
public final class LetterinoClient {
    private LetterinoClient() {
    }

    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof LetterinoBlockEntity) {
            mc.setScreen(new LetterinoScreen(pos));
        }
    }
}
