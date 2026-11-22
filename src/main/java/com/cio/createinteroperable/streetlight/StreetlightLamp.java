package com.cio.createinteroperable.streetlight;

import net.minecraft.nbt.CompoundTag;

/**
 * The Streetlight's 120 V / 25 W lamp, whichever grid measures its voltage.
 *
 * <ul>
 *   <li>While its photocell/mode switch is closed ({@link #setSwitchedOn}) and
 *   the bulb is whole, it is {@link #energised()}: the grid side wires it as a
 *   {@link Streetlight#LAMP_RESISTANCE} load across the two pins.</li>
 *   <li>Below {@link Streetlight#STRIKE_VOLTAGE} (98&nbsp;V) it is dark. From there up to
 *   {@link Streetlight#FULL_VOLTAGE} (115&nbsp;V) it browns out: lit at 50&ndash;100% output. From
 *   there to {@link Streetlight#MAX_VOLTAGE} (331&nbsp;V) it is fully on. A new state must hold for
 *   {@link #DEBOUNCE_TICKS} ticks before it shows, so a supply hovering on a
 *   threshold can't make it flicker every tick.</li>
 *   <li>Above {@link Streetlight#MAX_VOLTAGE} while energised, the bulb burns out
 *   at once ({@link #update} says so, for the grid side's effects) and stays
 *   open-circuit until {@link #repair} (a new bulb).</li>
 * </ul>
 */
public final class StreetlightLamp {
    private static final int DEBOUNCE_TICKS = 10;

    private boolean broken;
    /** Last switch state pushed by the block entity; kept so the lamp behaves while its chunk is unloaded. */
    private boolean switchedOn;
    private Streetlight.Bulb shown = Streetlight.Bulb.OFF;
    private Streetlight.Bulb pending = Streetlight.Bulb.OFF;
    private int pendingTicks;

    public boolean energised() {
        return switchedOn && !broken;
    }

    public boolean broken() {
        return broken;
    }

    public void setSwitchedOn(boolean switchedOn) {
        this.switchedOn = switchedOn;
    }

    /** One solved tick at {@code voltage} across the pins; true if the bulb burnt out just now. */
    public boolean update(double voltage) {
        if (broken) {
            shown = Streetlight.Bulb.BROKEN;
            return false;
        }
        if (energised() && voltage > Streetlight.MAX_VOLTAGE) {
            broken = true;
            shown = pending = Streetlight.Bulb.BROKEN;
            return true;
        }
        Streetlight.Bulb target = target(voltage);
        if (target == pending) {
            pendingTicks++;
        } else {
            pending = target;
            pendingTicks = 0;
        }
        if (pending != shown && pendingTicks >= DEBOUNCE_TICKS) {
            shown = pending;
        }
        return false;
    }

    /** The bulb to show now. */
    public Streetlight.Bulb bulb() {
        return shown;
    }

    /** How effective the shown bulb is at {@code voltage}: 0 when dark, 0.5..1 when lit. */
    public double effectiveness(double voltage) {
        return shown.lit() ? Streetlight.effectiveness(voltage) : 0.0;
    }

    /** The power the lamp draws at {@code voltage}. */
    public double power(double voltage) {
        return energised() ? voltage * voltage / Streetlight.LAMP_RESISTANCE : 0.0;
    }

    /** A fresh bulb: back to dark, re-strikes normally. */
    public void repair() {
        broken = false;
        shown = pending = Streetlight.Bulb.OFF;
        pendingTicks = 0;
    }

    private Streetlight.Bulb target(double voltage) {
        if (!switchedOn || voltage < Streetlight.STRIKE_VOLTAGE) {
            return Streetlight.Bulb.OFF;
        }
        return voltage >= Streetlight.FULL_VOLTAGE ? Streetlight.Bulb.ON : Streetlight.Bulb.BROWN;
    }

    public void read(CompoundTag tag) {
        broken = tag.getBoolean("Broken");
        switchedOn = tag.getBoolean("SwitchedOn");
        if (broken) {
            shown = pending = Streetlight.Bulb.BROKEN;
        }
    }

    public void write(CompoundTag tag) {
        tag.putBoolean("Broken", broken);
        tag.putBoolean("SwitchedOn", switchedOn);
    }
}
