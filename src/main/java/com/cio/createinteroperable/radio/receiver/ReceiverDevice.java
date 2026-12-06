package com.cio.createinteroperable.radio.receiver;

/**
 * A radio receiver block entity of CIO's own (the Bling Radio), as opposed to a third-party block
 * made into one by the {@code radio_receivers} tag alone (Beachparty's radio). It keeps its own
 * tuning and controls, pushes them to {@link ReceiverBlocks#tune}, and answers for its own power
 * and pins; {@link ReceiverBlocks} opens no screen for it.
 */
public interface ReceiverDevice {
    /** No such pin. */
    int NO_NODE = -1;

    /** Whether it has power to play right now (wired supply or Power Kit network). Authoritative on the server; a block entity may answer a synced copy on the client. */
    boolean receiverPowered();

    /** The CEE node of its antenna pin (RX antennas wired to it join its own aerial), or {@link #NO_NODE}. */
    int receiverAntennaNode();

    /** The CEE node of its speaker-out pin, or {@link #NO_NODE}. */
    default int receiverSpeakerNode() {
        return NO_NODE;
    }
}
