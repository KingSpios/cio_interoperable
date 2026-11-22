package com.newclear.ccceaddon.lua;

import dan200.computercraft.api.peripheral.IPeripheral;

/**
 * COMPILE-ONLY STUB of the ComputerCraft CEE Addon's interface, signatures copied from
 * its 1.0.0+314b2cb jar (mod version 1.0.42). Never packaged: the addon's real class is
 * what loads in game. A block entity implementing it is a peripheral the addon's
 * computers reach over a Peripheral Cable ({@code cee.getPeripheral(pin)}).
 */
public interface CEEPeripheralSource {
    IPeripheral peripheral();

    boolean isPeripheralLive();

    String sourceName();
}
