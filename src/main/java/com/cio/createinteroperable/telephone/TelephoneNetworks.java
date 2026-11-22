package com.cio.createinteroperable.telephone;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * The name of the network a phone is on, for its visor's top row: an optional module installs a
 * namer ({@code ComputerModule}: the label of the Radio Telephone Interconnect serving the phone's
 * tap wire). Server-side; needs no optional mod. No namer, or none with an answer: "" (the visor
 * then reads as a local line).
 */
public final class TelephoneNetworks {
    private static final List<Function<TelephoneNode, String>> NAMERS = new CopyOnWriteArrayList<>();

    private TelephoneNetworks() {
    }

    /** {@code namer} answers a phone's network name, or null when it has none to give. */
    public static void register(Function<TelephoneNode, @Nullable String> namer) {
        NAMERS.add(namer);
    }

    static String nameOf(TelephoneNode phone) {
        for (Function<TelephoneNode, String> namer : NAMERS) {
            String name = namer.apply(phone);
            if (name != null) {
                return name;
            }
        }
        return "";
    }
}
