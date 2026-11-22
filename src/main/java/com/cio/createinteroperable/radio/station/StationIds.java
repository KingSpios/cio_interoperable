package com.cio.createinteroperable.radio.station;

import net.minecraft.core.BlockPos;

/**
 * Sender ids for CIO stations on the air (what computers see as {@code from} in
 * {@code cee_radio_message}): fixed for a phone's position, negative so they never clash with a
 * computer's id. A Radio Telephone's TeleLink id is the one for its own position; an interconnect
 * sends a carried wired phone's side of a call under the wired phone's.
 */
public final class StationIds {

    private StationIds() {
    }

    /** The sender id of the phone at {@code pos}. */
    public static int of(BlockPos pos) {
        long h = pos.asLong() * 0x9E3779B97F4A7C15L;
        return -1 - (int) Math.floorMod(h >>> 1, 1_000_000_000L);
    }
}
