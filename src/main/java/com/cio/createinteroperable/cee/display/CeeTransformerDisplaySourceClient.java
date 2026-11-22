package com.cio.createinteroperable.cee.display;

import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.minecraft.network.chat.Component;

import java.util.Arrays;

/** Client half of {@link CeeTransformerDisplaySource} (and the regulator's): the Display Link screen's value selector. */
final class CeeTransformerDisplaySourceClient {
    private CeeTransformerDisplaySourceClient() {
    }

    static void addModeInput(ModularGuiLineBuilder builder, String configKey, String prefix) {
        builder.addSelectionScrollInput(0, 120, (input, label) -> input.forOptions(
                Arrays.stream(CeeTransformerDisplaySource.MODES)
                        .<Component>map(mode -> Component.translatable(prefix + mode))
                        .toList()),
                configKey);
    }
}
