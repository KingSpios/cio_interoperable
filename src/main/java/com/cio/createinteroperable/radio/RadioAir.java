package com.cio.createinteroperable.radio;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The air, as CIO sees it: the {@link AirBackend} that propagates signals (installed by the
 * module that brings the network), and the {@link TransmissionHandler}s every message on it is
 * handed to (radio reception, the phones' TeleLink). Without a backend nothing is heard.
 */
public final class RadioAir {

    @Nullable
    private static volatile AirBackend backend;
    private static final List<TransmissionHandler> HANDLERS = new CopyOnWriteArrayList<>();

    private RadioAir() {
    }

    /** Installs the network. Mod construction, once. */
    public static void install(AirBackend air) {
        backend = air;
    }

    /** The network, or null when none is installed. */
    @Nullable
    public static AirBackend backend() {
        return backend;
    }

    /** {@code handler} is told of every message on the air from now on. Mod construction. */
    public static void onHeard(TransmissionHandler handler) {
        HANDLERS.add(handler);
    }

    /** A message went on the air: every handler hears it. Returns how many devices took it. Server thread. */
    public static int heard(Transmission transmission) {
        int took = 0;
        for (TransmissionHandler handler : HANDLERS) {
            took += handler.heard(transmission);
        }
        return took;
    }
}
