package com.cio.createinteroperable.trafficsignal.client;

import com.cio.createinteroperable.trafficsignal.*;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Client-only entry point: opens the Traffic Light's and the Train Signal's screens. Called from the blocks only on the client. */
public final class TrafficSignalClient {
    private TrafficSignalClient() {
    }

    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof TrafficSignalBlockEntity) {
            mc.setScreen(new TrafficSignalScreen(pos));
        }
    }

    public static void openFlaresley(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof TrainSignalBlockEntity) {
            mc.setScreen(new TrainSignalScreen(pos));
        }
    }
}
