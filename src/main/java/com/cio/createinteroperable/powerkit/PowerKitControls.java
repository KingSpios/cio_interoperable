package com.cio.createinteroperable.powerkit;

import net.minecraft.nbt.CompoundTag;

/**
 * The tier-4 control panel's levers ({@link PowerKitPanel}): a main lever and one per
 * output set (Line Outlet, 120&nbsp;V, 12&nbsp;V &mdash; all regulated). Each is a
 * vertical slider with {@link #OFF_STEP} detents below ON; every detent drops the
 * power it passes by 20&nbsp;% and the bottom one is OFF. A feed gets the product of
 * the main lever and its own.
 *
 * <p>Power, not voltage, is what drops 20&nbsp;% a step, so the kits scale their
 * output voltages by {@link #voltageFactor} = &radic;power (a resistive load draws
 * V&sup2;/R). The kits' existing brownout threshold (80&nbsp;% of nominal voltage)
 * therefore trips wherever it physically falls &mdash; on the 60&nbsp;% detent.</p>
 *
 * <p>Protocol-neutral, held by both kit families' substation BlockEntities (tiers
 * 2&ndash;4; only tier 4 has the panel, so tiers 2&ndash;3 stay at full power).</p>
 */
public final class PowerKitControls {

    public enum Lever {
        MAIN, LINE, MV, LV;

        private String nbtKey() {
            // LINE was HV before the Line Outlet replaced the HV pass-through; keep its saved key.
            return this == LINE ? "LeverHV" : "Lever" + name();
        }
    }

    /** The bottom detent: OFF. Detent 0 is full power. */
    public static final int OFF_STEP = 5;
    /** Power each detent removes. */
    public static final double STEP_FRACTION = 0.2;

    private final int[] steps = new int[Lever.values().length];

    public int step(Lever lever) {
        return steps[lever.ordinal()];
    }

    /** Sets a lever's detent (clamped). Returns true if it moved. */
    public boolean set(Lever lever, int step) {
        int clamped = Math.max(0, Math.min(OFF_STEP, step));
        if (steps[lever.ordinal()] == clamped) {
            return false;
        }
        steps[lever.ordinal()] = clamped;
        return true;
    }

    /** This lever's own power fraction: 1.0 at the top detent, 0 at OFF. */
    public double powerFraction(Lever lever) {
        return powerAtStep(step(lever));
    }

    /** Power fraction an output set actually gets: the main lever times its own. */
    public double feedPower(Lever feed) {
        return feed == Lever.MAIN ? powerFraction(Lever.MAIN) : powerFraction(Lever.MAIN) * powerFraction(feed);
    }

    /** Output voltage factor for {@link #feedPower}: &radic;power. */
    public double voltageFactor(Lever feed) {
        return Math.sqrt(feedPower(feed));
    }

    public static double powerAtStep(int step) {
        return Math.max(0.0, 1.0 - STEP_FRACTION * step);
    }

    public void write(CompoundTag tag) {
        for (Lever lever : Lever.values()) {
            tag.putInt(lever.nbtKey(), steps[lever.ordinal()]);
        }
    }

    public void read(CompoundTag tag) {
        for (Lever lever : Lever.values()) {
            set(lever, tag.getInt(lever.nbtKey()));
        }
    }
}
