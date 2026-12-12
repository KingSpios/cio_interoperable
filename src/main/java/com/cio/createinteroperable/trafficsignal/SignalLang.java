package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.CreateInteroperable;
import net.createmod.catnip.lang.LangBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The signals' player-facing text, in CIO's lang files ({@code createinteroperable.traffic_signal.*},
 * {@code createinteroperable.train_signal.*}). The Create {@link LangBuilder} forms are for goggle readouts; Create is
 * always there with the signals, since they need Create: Interoperable.
 */
public final class SignalLang {
    private SignalLang() {
    }

    public static MutableComponent component(String key, Object... args) {
        return Component.translatable(CreateInteroperable.ID + "." + key, args);
    }

    public static LangBuilder translate(String key, Object... args) {
        return new LangBuilder(CreateInteroperable.ID).translate(key, args);
    }

    /** A builder holding empty text, for the "nothing" side of a conditional add. */
    public static LangBuilder empty() {
        return new LangBuilder(CreateInteroperable.ID).text("");
    }
}
