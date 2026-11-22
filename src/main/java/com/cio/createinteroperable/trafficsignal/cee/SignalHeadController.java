package com.cio.createinteroperable.trafficsignal.cee;

/**
 * A signal head's block entity as {@link TrafficSignalDevice} drives it: the Traffic Light's and the
 * Flaresley Train Signal's. The lamp code is the head's own encoding of which lamps (and colours)
 * should light; the device only needs {@link #lampCount} of it to size its load, and hands back what
 * actually lit (the same code, or 0 without power).
 */
public interface SignalHeadController {
    /** The lamps wanted lit this tick, in the head's own code. */
    int wantedLamps();

    /** How many lamps {@code lamps} lights (each draws {@link TrafficSignalDevice#LAMP_WATTS}). */
    int lampCount(int lamps);

    /** From the device, every tick: the supply's verdict and the lamps that are lit. */
    void applyOutput(boolean powered, int lit, boolean brownout, double volts, double watts, boolean poleFed);

    boolean isRemoved();
}
