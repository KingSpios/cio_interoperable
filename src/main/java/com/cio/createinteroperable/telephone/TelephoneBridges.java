package com.cio.createinteroperable.telephone;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Ways for one phone to reach another other than its own tap wire: an optional module
 * installs one ({@code ComputerModule}: the Radio Telephone Interconnect, which joins radio
 * phones to the wired phones on its tap, and the wired phones of two interconnects' taps to
 * each other over a radio trunk). {@link TelephoneNode#canReach} asks these after the wire,
 * so phones never need to know which module bridged them. Needs no optional mod.
 */
public final class TelephoneBridges {

    /** One kind of bridge. Server-side callers only; must not call {@link TelephoneNode#canReach} itself. */
    @FunctionalInterface
    public interface Bridge {
        boolean reaches(TelephoneNode from, TelephoneNode to);

        /**
         * Whether a call from {@code from} to {@code to} that this bridge carries can't start
         * because the bridge has no channel free; a bridge that takes channels claims one here.
         * Asked by the caller's dial ({@link TelephoneNode#channelBusyForIncoming}).
         */
        default boolean channelBusy(TelephoneNode from, TelephoneNode to) {
            return false;
        }
    }

    private static final List<Bridge> BRIDGES = new CopyOnWriteArrayList<>();

    private TelephoneBridges() {
    }

    public static void register(Bridge bridge) {
        BRIDGES.add(bridge);
    }

    static boolean reaches(TelephoneNode from, TelephoneNode to) {
        for (Bridge bridge : BRIDGES) {
            if (bridge.reaches(from, to)) {
                return true;
            }
        }
        return false;
    }

    static boolean channelBusy(TelephoneNode from, TelephoneNode to) {
        for (Bridge bridge : BRIDGES) {
            if (bridge.channelBusy(from, to)) {
                return true;
            }
        }
        return false;
    }
}
