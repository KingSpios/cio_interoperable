package com.cio.createinteroperable.cee.display.client;

import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import com.cio.createinteroperable.cee.display.CeeTransformerDisplaySource;

/** Client half of {@link CeeTransformerDisplaySource} (and the regulator's): the Display Link screen's value selector. */
public final class CeeTransformerDisplaySourceClient {
    private CeeTransformerDisplaySourceClient() {
    }

    public static void addModeInput(ModularGuiLineBuilder builder, String configKey, String prefix) {
        builder.addSelectionScrollInput(0, 120, (input, label) -> input.forOptions(
                Arrays.stream(CeeTransformerDisplaySource.MODES)
                        .<Component>map(mode -> Component.translatable(prefix + mode))
                        .toList()),
                configKey);
    }
}
