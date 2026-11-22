package com.cio.createinteroperable.telephone;

import net.minecraft.network.chat.Component;

/**
 * A phone that can route its calls more than one way (the Radio Telephone: its own antennas, a
 * Radio Telephone Interconnect on its wire, or the wire alone), as its screen and
 * {@link RadioRoutePacket} see it. Protocol-neutral, so the core screen needs no optional mod.
 */
public interface RadioRouting {
    int DIRECT = 0, RTI = 1, OFF = 2;
    /** No interconnect lock: the nearest one on the wire. */
    int NO_LOCK = 0;
    int MAX_LOCK = 9999;

    /** {@link #DIRECT}, {@link #RTI} or {@link #OFF}. */
    int routeIndex();

    /** The interconnect ID it is locked to, or {@link #NO_LOCK}. */
    int rtiLock();

    void setRouting(int route, int lock);

    /** Finds the nearest interconnect its wire reaches; the answer shows on the screen's LCD a while. */
    void pingRti();

    /** The screen LCD's line: a ping's answer while it shows, else the route and its interconnect (client). */
    Component routingReadout();

    /** The last ping found an interconnect: its ID (to offer for the lock), else {@link #NO_LOCK} (client). */
    int pingedId();
}
