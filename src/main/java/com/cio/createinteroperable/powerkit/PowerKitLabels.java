package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.Lang;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What each Power Kit nub is called when hovered with a wire &mdash; the PG
 * terminal names and the CEE node labels, so one nub reads the same on either
 * grid. Bottom nubs are the "Power Kit Intake", top nubs the outlets
 * ("+12V Outlet" / "−12V Outlet", …) and, on tiers 3&ndash;4, the "Line
 * Outlet", whose voltage is the kit's own setting rather than a fixed one.
 *
 * <p>PG hands a terminal's name out with only the blockstate (no position, so
 * no BlockEntity), so on the multi-tap tiers the PG intake label carries no
 * voltage. CEE's {@code getNodeLabel} does get the position, so the CEE intake
 * label follows the selected tap and the CEE Line Outlet label shows its
 * selected voltage; the PG Line Outlet label can only say "Line Outlet".
 * Carries no PG or CEE import, so both sides can share it.</p>
 */
public final class PowerKitLabels {

    private PowerKitLabels() {
    }

    /** Intake nub; {@code volts} is null when the tap can't be known (PG, multi-tap tiers). */
    public static MutableComponent intake(String volts, boolean positive) {
        String sign = positive ? "+" : "−";
        return volts == null
                ? Lang.component("powerkit.intake_nub", sign)
                : Lang.component("powerkit.intake_nub_volts", volts, sign);
    }

    /** Outlet nub, e.g. {@code "+12V Outlet"}. */
    public static MutableComponent outlet(String volts, boolean positive) {
        return Lang.component("powerkit.outlet_nub", positive ? "+" : "−", volts);
    }

    /** Stands for the Line Outlet in a CEE {@code outlets} list (see {@link #ceeNode}). */
    public static final String LINE = "LINE";

    /**
     * Line Outlet nub (tiers 3&ndash;4, pins 2/3), e.g. {@code "+Line Outlet"}, or
     * {@code "+Line Outlet (240V)"} when the selected voltage is known (CEE only).
     */
    public static MutableComponent line(String volts, boolean positive) {
        String sign = positive ? "+" : "−";
        return volts == null
                ? Lang.component("powerkit.line_nub", sign)
                : Lang.component("powerkit.line_nub_volts", sign, volts);
    }

    /** The signal nub ({@link PowerKitSignalNub}), also the CPG Telephone's: takes a Peripheral Cable to a computer. */
    public static MutableComponent signal() {
        return Lang.component("computer.signal_nub");
    }

    /** "120V", "240V", "1kV" &mdash; the intake tap as a nub label reads it. */
    public static String volts(double v) {
        return v >= 1000.0
                ? (v % 1000.0 == 0 ? String.valueOf((int) (v / 1000.0)) : String.valueOf(v / 1000.0)) + "kV"
                : (int) Math.round(v) + "V";
    }

    /**
     * CEE node id &rarr; label. Ids 0/1 are always the intake; from id 2 on,
     * each +/- pair is the next entry of {@code outlets} (e.g. {@code {"120V",
     * "12V"}} for tier 2, {@code {LINE, "120V", "12V"}} for tiers 3&ndash;4),
     * matching {@code DebRectifierBlockEntity#buildCircuit}'s terminal order.
     * {@code lineVolts} is the Line Outlet's selected voltage, or null.
     */
    public static MutableComponent ceeNode(int id, String intakeVolts, String lineVolts, String[] outlets) {
        boolean positive = id % 2 == 0;
        if (id < 2) {
            return intake(intakeVolts, positive);
        }
        int pair = (id - 2) / 2;
        if (pair >= outlets.length) {
            return Lang.component("powerkit.power_kit");
        }
        return LINE.equals(outlets[pair]) ? line(lineVolts, positive) : outlet(outlets[pair], positive);
    }
}
