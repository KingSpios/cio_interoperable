package com.cio.createinteroperable.radio.station;

import net.minecraft.core.BlockPos;

/**
 * A CIO block on the air with its own antenna pins: the Radio Telephone (one channel at a time)
 * and the Radio Telephone Interconnect (one channel per call it carries). {@link RadioLinks}
 * finds its antennas, measures its links and puts it on the air through this.
 */
public interface RadioStation {

    BlockPos getBlockPos();

    /** The RF level, 0-32 (0 is silent). */
    int txLevel();

    RadioLinks radioLinks();

    /** Node of the pin cabled to transmitting antennas / dishes. */
    int txNode();

    /** Node of the pin cabled to receiving antennas / dishes. */
    int rxNode();

    /** Whether it is transmitting on {@code channel} now. */
    boolean transmitsOn(int channel);
}
