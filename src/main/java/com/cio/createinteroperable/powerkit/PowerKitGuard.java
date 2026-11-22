package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.ui.GoggleText;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Overvoltage on a Power Kit's intake, shared by every tier of both families (protocol-neutral:
 * each base BlockEntity holds one and feeds it the solved intake volts and the selected tap).
 *
 * <p>Bands, measured as intake / tap ({@link #ratio}):</p>
 * <ul>
 *   <li><b>&le; {@link #WARN}</b> normal. The intake is a regulated converter: from the tap up to
 *       {@link #WARN} it draws the power it bills (constant power, {@link #loadVolts}), not the
 *       V&sup2;/R a plain resistor would.</li>
 *   <li><b>{@link #WARN}&ndash;{@link #UNREGULATED}</b> warning: the converter stops adapting, the
 *       extra power the grid pushes in becomes heat ({@link #excessHeatWatts}), the goggles warn,
 *       the CPG kits hum louder. Outlets still hold their voltage.</li>
 *   <li><b>{@link #UNREGULATED}&ndash;{@link #FLASHOVER}</b> regulation lost: outlets rise with the
 *       intake ({@link DebTier#regulatedEmf}), sparks fly, and a stress timer
 *       ({@link #STRESS_TICKS}) burns down to a detonation; dropping back lets it cool off.</li>
 *   <li><b>&gt; {@link #FLASHOVER}</b> flashover: the kit explodes ({@link #FLASH_TICKS} ticks in a
 *       row, so a single solver transient doesn't).</li>
 * </ul>
 * <p>Only an energised kit is stressed: switched off (or relay-tripped) its intake is open.</p>
 */
public final class PowerKitGuard {

    public static final double WARN = 1.10;
    public static final double UNREGULATED = 1.30;
    public static final double FLASHOVER = 2.00;
    /** Ticks in the unregulated band before the converter fails. */
    public static final int STRESS_TICKS = 200;
    /** Consecutive ticks past {@link #FLASHOVER} before the flashover. */
    public static final int FLASH_TICKS = 3;
    /** Intake below this (V) is "no intake": nothing is judged. */
    private static final double MIN_VOLTS = 1.0;

    public enum Band { NORMAL, WARN, UNREGULATED, FLASHOVER }

    public enum Verdict { OK, FAIL }

    private double ratio;
    private int stress;
    private int flash;

    /** Server: once per tick, from the last solve. Returns {@link Verdict#FAIL} when the kit should blow. */
    public Verdict tick(double intakeVolts, double tapVolts, boolean energised) {
        ratio = tapVolts > 0.0 && intakeVolts >= MIN_VOLTS ? intakeVolts / tapVolts : 0.0;
        Band band = band();
        if (!energised) {
            flash = 0;
            stress = Math.max(0, stress - 1);
            return Verdict.OK;
        }
        flash = band == Band.FLASHOVER ? flash + 1 : 0;
        if (band == Band.UNREGULATED || band == Band.FLASHOVER) {
            stress++;
        } else {
            stress = Math.max(0, stress - 1);
        }
        return flash >= FLASH_TICKS || stress >= STRESS_TICKS ? Verdict.FAIL : Verdict.OK;
    }

    public double ratio() {
        return ratio;
    }

    public Band band() {
        return bandOf(ratio);
    }

    public static Band bandOf(double ratio) {
        return ratio > FLASHOVER ? Band.FLASHOVER
                : ratio > UNREGULATED ? Band.UNREGULATED
                : ratio > WARN ? Band.WARN : Band.NORMAL;
    }

    /** 0 &rarr; 1 progress of the unregulated-band stress timer. */
    public float stressProgress() {
        return Mth.clamp(stress / (float) STRESS_TICKS, 0f, 1f);
    }

    /**
     * The voltage the intake's load resistance is sized for ({@code R = V&sup2; / P}): the tap,
     * or the measured intake between the tap and {@link #WARN} &times; tap, so in that range the
     * kit draws what it bills. Below the tap it stays resistive (as before), above {@link #WARN}
     * it stops adapting and the excess flows.
     */
    public double loadVolts(double tapVolts) {
        double measured = ratio * tapVolts;
        return Mth.clamp(measured, tapVolts, tapVolts * WARN);
    }

    /**
     * Power the grid pushes into the intake's load beyond what the outlets bill, as heat (W):
     * {@code I&sup2; R_load - billed}, with {@code I} from the measured intake volts across the
     * intake's total resistance. Zero up to {@link #WARN}.
     */
    public static double excessHeatWatts(double intakeVolts, double totalResistance, double internalResistance,
                                         double billedWatts) {
        if (totalResistance <= 0.0) {
            return 0.0;
        }
        double current = intakeVolts / totalResistance;
        double intoLoad = current * current * Math.max(0.0, totalResistance - internalResistance);
        return Math.max(0.0, intoLoad - billedWatts);
    }

    /** Outlet EMF scale for the intake ratio: 1 up to {@link #UNREGULATED}, then rising with the excess. */
    public static double outletRise(double ratio) {
        return ratio > UNREGULATED ? 1.0 + (ratio - UNREGULATED) : 1.0;
    }

    // --- goggles ------------------------------------------------------------------------

    private static final String GK = "createinteroperable.goggle.power_kit.";

    /** Headline (always) + explanation (sneaking) while the intake is past {@link #WARN}. */
    public void appendGoggle(List<Component> tooltip, boolean sneaking, double tapVolts) {
        Band band = band();
        if (band == Band.NORMAL) {
            return;
        }
        ChatFormatting colour = band == Band.WARN ? ChatFormatting.GOLD : ChatFormatting.RED;
        String volts = Long.toString(Math.round(ratio * tapVolts));
        CreateLang.builder()
                .add(Component.translatable(GK + "overvoltage_short", volts, PowerKitLabels.volts(tapVolts))
                        .withStyle(colour, ChatFormatting.BOLD))
                .forGoggles(tooltip, 1);
        if (band != Band.WARN && stress > 0) {
            CreateLang.builder()
                    .add(Component.translatable(GK + "overvoltage_stress",
                            Component.literal(Integer.toString(Math.round(stressProgress() * 100f))).withStyle(ChatFormatting.RED)))
                    .style(ChatFormatting.GRAY)
                    .forGoggles(tooltip, 1);
        }
        if (sneaking) {
            GoggleText.wrapped(tooltip, Component.translatable(GK + "overvoltage_" + band.name().toLowerCase(java.util.Locale.ROOT)),
                    colour, 1);
        }
    }

    // --- NBT (synced: the client draws sparks / the panel tints from it) ----------------

    public void write(CompoundTag tag) {
        tag.putFloat("OvRatio", (float) ratio);
        tag.putInt("OvStress", stress);
    }

    public void read(CompoundTag tag) {
        ratio = tag.getFloat("OvRatio");
        stress = tag.getInt("OvStress");
    }
}
