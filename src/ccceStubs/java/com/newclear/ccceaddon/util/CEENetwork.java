package com.newclear.ccceaddon.util;

import dan200.computercraft.shared.computer.core.ServerComputer;

/** COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's message queues. Signatures from its 1.0.0+314b2cb jar. */
public final class CEENetwork {
    private CEENetwork() {
    }

    /**
     * Queues a radio message for {@code sc}: it arrives as {@code cee_radio_message(channel,
     * senderId, payload, distance, margin)}, {@code air} = {channel, distance, margin}.
     * False when the computer is off or its queue is full.
     */
    public static boolean offerRadio(long now, ServerComputer sc, Object[] air, int senderId, Object payload, boolean bulk) {
        throw new AssertionError("stub");
    }

    /** Whether {@code payload} goes in the bulk queue (large messages, e.g. audio). */
    public static boolean isBulk(Object payload) {
        throw new AssertionError("stub");
    }
}
