package com.cio.createinteroperable.manual.client;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/** Client entry point for the Interoperable Manual (the item calls this only on the client). */
public final class ManualClient {
    private ManualClient() {
    }

    /** Opens the manual: at the page covering {@code itemId} if there is one, else where it was left. */
    public static void open(@Nullable String itemId) {
        Minecraft.getInstance().setScreen(new ManualScreen(itemId));
    }
}
