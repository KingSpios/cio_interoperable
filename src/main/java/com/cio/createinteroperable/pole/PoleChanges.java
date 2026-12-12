package com.cio.createinteroperable.pole;

/**
 * A counter bumped whenever any Utility Pole block or arm is placed, changes state or is removed, or a pole's fittings
 * (layout) change. CEE pole devices cache what they read from the world and re-read it only when this moves (or on
 * their slow safety refresh): the 0.1.474 Roofino profile had every pole doing block, block entity and node lookups
 * every tick, 4.9 % of the server thread. Pole edits are rare, so one world-wide counter is enough.
 */
public final class PoleChanges {
    private static volatile int epoch;

    private PoleChanges() {
    }

    public static int epoch() {
        return epoch;
    }

    public static void bump() {
        epoch++;
    }
}
