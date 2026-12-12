package com.cio.createinteroperable.api.client;

import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/** CIO's Create-style screen pieces, so add-on screens match CIO's own. Client only. */
public final class ScreenStyleApi {
    private ScreenStyleApi() {
    }

    /** Header bar colours. */
    public enum HeaderColour {
        SLATE(CreateStyle.Header.SLATE),
        GREEN(CreateStyle.Header.GREEN),
        AMBER(CreateStyle.Header.AMBER),
        RED(CreateStyle.Header.RED),
        GRAY(CreateStyle.Header.GRAY);

        private final CreateStyle.Header style;

        HeaderColour(CreateStyle.Header style) {
            this.style = style;
        }
    }

    /** The title bar of a CIO card screen whose frame starts at ({@code left}, {@code top}); {@code tag} is the right-hand note. */
    public static void header(GuiGraphics g, Font font, int left, int top, HeaderColour colour, Component title, @Nullable String tag) {
        CreateStyle.header(g, font, left, top, colour.style, title, tag);
    }
}
