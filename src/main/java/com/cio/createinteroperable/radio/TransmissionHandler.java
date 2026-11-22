package com.cio.createinteroperable.radio;

/** Told of every {@link Transmission} on the air ({@link RadioAir#onHeard}). Server thread. */
@FunctionalInterface
public interface TransmissionHandler {

    /** Returns how many devices took it as addressed to them (added to what the sender's {@code transmit} returns). */
    int heard(Transmission transmission);
}
