package com.cio.createinteroperable.compat;

/**
 * Implemented on Create Train Navigator's Advanced Display block entity by
 * {@code CrnDisplayNodeMixin}: whether the display needs grid power, per the
 * server's {@code crnDisplays.requirePower} (a SERVER config, synced to clients).
 */
public interface CrnDisplayPowerGate {

    /** The server's {@code crnDisplays.requirePower}. */
    boolean cio$crnPowerGated();
}
