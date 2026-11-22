package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.grid.Pool;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The Industrial (tier 4) Power Kit's protection and management, protocol-neutral: both families'
 * tier-4 BlockEntities hold one and implement {@link Host}.
 *
 * <ul>
 *   <li><b>Protection relay</b> ({@link Setting#OV}/{@link Setting#UV}/{@link Setting#OC}/{@link Setting#OT}):
 *       trips the kit (it behaves as switched off: intake open, outlets dead) instead of letting it
 *       explode. Overvoltage past {@link #OV_PICKUP} for {@link #OV_DELAY} ticks or past
 *       {@link PowerKitGuard#UNREGULATED} at once; undervoltage under {@link #UV_PICKUP} for
 *       {@link #UV_DELAY} ticks; overload = a pool faulting or past its hard cap; overheat at
 *       {@link #OT_PICKUP} of the limit. A redstone signal on the kit holds it tripped
 *       ({@link Cause#REMOTE}). {@link #reset} clears a trip once its cause is gone.</li>
 *   <li><b>Auto tap</b>: follows the measured intake to the nearest tap (at once past
 *       {@link PowerKitGuard#UNREGULATED}, else after {@link #AUTO_DELAY} ticks out of
 *       &plusmn;10&nbsp;%). Works while tripped or off, since an open intake still reads the line.</li>
 *   <li><b>Load shedding</b>: an overloaded 120&nbsp;V pool drops the Line Outlet, then the 120&nbsp;V
 *       feed, before it faults; each comes back once it fits again.</li>
 *   <li><b>Line Outlet breaker</b> (always): {@link #LINE_AMPS} at the outlet's voltage.</li>
 *   <li><b>Thermal derate</b>: near the overheat point and climbing, the MAIN lever steps down a
 *       detent every {@link #DERATE_PERIOD} ticks (not below {@link #DERATE_FLOOR}).</li>
 *   <li><b>Energy meter</b> (Wh per outlet set + intake, peak demand) and a <b>trip log</b>.</li>
 * </ul>
 */
public final class IndustrialControls {

    public static final double OV_PICKUP = 1.15;
    public static final int OV_DELAY = 10;
    public static final double UV_PICKUP = 0.80;
    public static final int UV_DELAY = 60;
    public static final double OT_PICKUP = 0.95;
    public static final int AUTO_DELAY = 40;
    /** Line Outlet breaker rating (A) at the outlet's own voltage. */
    public static final double LINE_AMPS = 50.0;
    public static final int LINE_DELAY = 40;
    public static final double LINE_INSTANT = 1.6;
    /** Ticks a shed outlet stays off before it may come back. */
    public static final int SHED_HOLD = 200;
    /** Ticks after which a shed outlet is retried even if the remembered draw would not fit. */
    public static final int SHED_RETRY = 1200;
    public static final int DERATE_PERIOD = 100;
    /** Degrees under the overheat point where derating starts. */
    public static final double DERATE_MARGIN = 40.0;
    /** The lowest MAIN detent derating goes to (60 % power). */
    public static final int DERATE_FLOOR = 2;
    public static final int LOG_SIZE = 8;

    public enum Setting {
        OV(true), UV(false), OC(true), OT(true), AUTO_TAP(false), SHED(true), DERATE(true);

        public final boolean byDefault;

        Setting(boolean byDefault) {
            this.byDefault = byDefault;
        }

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Trip causes (the first six) and other logged events. */
    public enum Cause {
        NONE, OVERVOLTAGE, UNDERVOLTAGE, OVERLOAD, OVERHEAT, REMOTE,
        LINE_BREAKER, SHED_LINE, SHED_120, RESTORED_LINE, RESTORED_120, DERATE, AUTO_TAP, RESET;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean isTrip() {
            return ordinal() >= OVERVOLTAGE.ordinal() && ordinal() <= REMOTE.ordinal();
        }
    }

    /** One log entry: what, the value that caused it (V, W, &deg;C, A, ...), the game time. */
    public record Event(Cause cause, float value, long time) {}

    /** What the kit gives this class. */
    public interface Host {
        /** Solved intake volts (server). */
        double liveIntakeVolts();

        int modeIndex();

        int intakeModeCount();

        double intakeModeVolts(int index);

        void setModeIndex(int index);

        float getTemperatureC();

        double overheatCelsius();

        float getLineFeedWatts();

        /** Watts out of the regulated 120 V feed pins. */
        float mv120FeedWatts();

        double lineVolts();

        double totalWatts(Pool pool);

        double poolSoftCapWatts(Pool pool);

        /** Real watts into the intake this tick. */
        double intakeWatts();

        PowerKitControls controls();

        /** The master lever (or switch) is off, regardless of the relay. */
        boolean manualSwitchedOff();

        /** A redstone signal reaches the kit. */
        boolean redstoneHeld();
    }

    private final boolean[] settings = new boolean[Setting.values().length];
    private Cause trip = Cause.NONE;
    private float tripValue;
    private boolean lineTripped;
    private boolean shedLine, shedMv;
    private float shedLineWatts, shedMvWatts;
    private int ovTicks, uvTicks, lineOverTicks, autoTicks, shedTicks, derateTicks;
    private float derateLastTemp = Float.NaN;
    private double whIntake, whMv, whLv, whLine;
    private float peakWatts;
    private long meterSince = -1;
    private final Deque<Event> log = new ArrayDeque<>();
    /** Synced mismatch flag for the panel lamp. */
    private boolean mismatch;

    public IndustrialControls() {
        for (Setting s : Setting.values()) {
            settings[s.ordinal()] = s.byDefault;
        }
    }

    // --- state -------------------------------------------------------------------------

    public boolean on(Setting setting) {
        return settings[setting.ordinal()];
    }

    public boolean set(Setting setting, boolean value) {
        if (settings[setting.ordinal()] == value) {
            return false;
        }
        settings[setting.ordinal()] = value;
        return true;
    }

    public boolean tripped() {
        return trip != Cause.NONE;
    }

    public Cause tripCause() {
        return trip;
    }

    public float tripValue() {
        return tripValue;
    }

    public boolean lineTripped() {
        return lineTripped;
    }

    /** Line Outlet off: breaker open or shed. */
    public boolean lineBlocked() {
        return lineTripped || shedLine;
    }

    /** 120 V feed shed. */
    public boolean mv120Blocked() {
        return shedMv;
    }

    public boolean shedLine() {
        return shedLine;
    }

    public boolean shedMv() {
        return shedMv;
    }

    public boolean mismatch() {
        return mismatch;
    }

    public double whIntake() {
        return whIntake;
    }

    public double whMv() {
        return whMv;
    }

    public double whLv() {
        return whLv;
    }

    public double whLine() {
        return whLine;
    }

    public float peakWatts() {
        return peakWatts;
    }

    public long meterSince() {
        return meterSince;
    }

    /** Newest first. */
    public List<Event> log() {
        return new ArrayList<>(log);
    }

    @Nullable
    public Event lastEvent() {
        return log.peekFirst();
    }

    private void record(Cause cause, double value, long now) {
        log.addFirst(new Event(cause, (float) value, now));
        while (log.size() > LOG_SIZE) {
            log.removeLast();
        }
    }

    // --- server tick -------------------------------------------------------------------

    /** Once per server tick, before the kit's own fault logic. Returns true if anything synced changed. */
    public boolean tick(Host h, long now) {
        boolean changed = false;
        if (meterSince < 0) {
            meterSince = now;
        }
        double v = h.liveIntakeVolts();
        double tap = h.intakeModeVolts(h.modeIndex());
        double ratio = tap > 0 && v >= 1.0 ? v / tap : 0.0;

        boolean mis = ratio > 0 && (ratio < 0.9 || ratio > 1.1);
        if (mis != mismatch) {
            mismatch = mis;
            changed = true;
        }

        // Auto tap: before the relay, so a wrong tap is fixed rather than tripped on.
        if (on(Setting.AUTO_TAP) && ratio > 0) {
            int best = nearestTap(h, v);
            double bestRatio = v / h.intakeModeVolts(best);
            if (best != h.modeIndex() && mis && bestRatio >= 0.85 && bestRatio <= 1.15) {
                if (ratio > PowerKitGuard.UNREGULATED || ++autoTicks >= AUTO_DELAY) {
                    h.setModeIndex(best);
                    record(Cause.AUTO_TAP, h.intakeModeVolts(best), now);
                    autoTicks = 0;
                    ovTicks = 0;
                    return true;
                }
            } else {
                autoTicks = 0;
            }
        }

        boolean energised = !h.manualSwitchedOff() && !tripped();
        if (!tripped()) {
            if (h.redstoneHeld()) {
                changed |= trip(Cause.REMOTE, 15, now);
            } else if (!h.manualSwitchedOff()) {
                if (on(Setting.OV) && ratio > OV_PICKUP) {
                    if (ratio > PowerKitGuard.UNREGULATED || ++ovTicks >= OV_DELAY) {
                        changed |= trip(Cause.OVERVOLTAGE, v, now);
                    }
                } else {
                    ovTicks = 0;
                }
                if (on(Setting.UV) && ratio < UV_PICKUP) {
                    if (++uvTicks >= UV_DELAY) {
                        changed |= trip(Cause.UNDERVOLTAGE, v, now);
                    }
                } else {
                    uvTicks = 0;
                }
                if (on(Setting.OT) && h.getTemperatureC() >= h.overheatCelsius() * OT_PICKUP) {
                    changed |= trip(Cause.OVERHEAT, h.getTemperatureC(), now);
                }
            }
        }

        // Line Outlet breaker.
        double lineCap = LINE_AMPS * Math.max(1.0, h.lineVolts());
        float lineW = h.getLineFeedWatts();
        if (!lineTripped && energised && lineW > lineCap) {
            if (lineW > lineCap * LINE_INSTANT || ++lineOverTicks >= LINE_DELAY) {
                lineTripped = true;
                lineOverTicks = 0;
                record(Cause.LINE_BREAKER, lineW / Math.max(1.0, h.lineVolts()), now);
                changed = true;
            }
        } else {
            lineOverTicks = 0;
        }

        // Bring shed outlets back once they fit.
        if (shedLine || shedMv) {
            shedTicks++;
            double used = h.totalWatts(Pool.MV), soft = h.poolSoftCapWatts(Pool.MV);
            if (!on(Setting.SHED)) {
                shedLine = shedMv = false;
                changed = true;
            } else if (shedTicks >= SHED_HOLD) {
                float back = shedMv ? shedMvWatts : shedLineWatts;
                if (used + back <= soft * 0.9 || shedTicks >= SHED_RETRY) {
                    if (shedMv) {
                        shedMv = false;
                        record(Cause.RESTORED_120, back, now);
                    } else {
                        shedLine = false;
                        record(Cause.RESTORED_LINE, back, now);
                    }
                    shedTicks = 0;
                    changed = true;
                }
            }
        }

        // Thermal derate: climbing near the limit -> MAIN down a detent per period.
        if (on(Setting.DERATE) && energised) {
            if (++derateTicks >= DERATE_PERIOD) {
                derateTicks = 0;
                float temp = h.getTemperatureC();
                boolean climbing = !Float.isNaN(derateLastTemp) && temp > derateLastTemp + 0.5f;
                derateLastTemp = temp;
                int step = h.controls().step(PowerKitControls.Lever.MAIN);
                if (temp >= h.overheatCelsius() - DERATE_MARGIN && climbing && step < DERATE_FLOOR) {
                    h.controls().set(PowerKitControls.Lever.MAIN, step + 1);
                    record(Cause.DERATE, temp, now);
                    changed = true;
                }
            }
        } else {
            derateTicks = 0;
            derateLastTemp = Float.NaN;
        }

        // Energy meter (Wh): one tick = 1/72000 h.
        if (energised) {
            double lv = h.totalWatts(Pool.LV), line = lineW, mv = Math.max(0.0, h.totalWatts(Pool.MV) - line);
            whIntake += h.intakeWatts() / 72000.0;
            whLv += lv / 72000.0;
            whMv += mv / 72000.0;
            whLine += line / 72000.0;
            float demand = (float) (lv + mv + line);
            if (demand > peakWatts) {
                peakWatts = demand;
            }
        }
        return changed;
    }

    private static int nearestTap(Host h, double volts) {
        int best = h.modeIndex();
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < h.intakeModeCount(); i++) {
            double d = Math.abs(Math.log(volts / h.intakeModeVolts(i)));
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private boolean trip(Cause cause, double value, long now) {
        if (tripped()) {
            return false;
        }
        trip = cause;
        tripValue = (float) value;
        ovTicks = uvTicks = 0;
        record(cause, value, now);
        return true;
    }

    /**
     * The kit's own fault logic asks before it explodes: true if the relay catches this (and the kit
     * is now tripped, so it must not explode). Overvoltage failures are caught by {@link Setting#OV},
     * overloads by {@link Setting#OC}, overheating by {@link Setting#OT}.
     */
    public boolean catches(Cause cause, double value, long now) {
        Setting element = switch (cause) {
            case OVERVOLTAGE -> Setting.OV;
            case OVERLOAD -> Setting.OC;
            case OVERHEAT -> Setting.OT;
            default -> null;
        };
        if (element == null || !on(element)) {
            return false;
        }
        trip(cause, value, now);
        return true;
    }

    /**
     * An overloaded 120 V pool sheds the Line Outlet, then the 120 V feed (only those drawing power).
     * Returns true if something was shed (the caller then restarts its overload count).
     */
    public boolean shed(Pool pool, Host h, long now) {
        if (!on(Setting.SHED) || pool != Pool.MV) {
            return false;
        }
        if (!shedLine && !lineTripped && h.getLineFeedWatts() > 1f) {
            shedLine = true;
            shedLineWatts = h.getLineFeedWatts();
            shedTicks = 0;
            record(Cause.SHED_LINE, shedLineWatts, now);
            return true;
        }
        if (!shedMv && h.mv120FeedWatts() > 1f) {
            shedMv = true;
            shedMvWatts = h.mv120FeedWatts();
            shedTicks = 0;
            record(Cause.SHED_120, shedMvWatts, now);
            return true;
        }
        return false;
    }

    /**
     * Reset button: clears the trip (and the Line Outlet breaker) once the cause is gone. Returns
     * null on success, else the lang key (under {@code powerkit.relay.}) of why not.
     */
    @Nullable
    public String reset(Host h, long now) {
        if (!tripped() && !lineTripped) {
            return "nothing_to_reset";
        }
        double tap = h.intakeModeVolts(h.modeIndex());
        double ratio = tap > 0 ? h.liveIntakeVolts() / tap : 0.0;
        switch (trip) {
            case REMOTE -> {
                if (h.redstoneHeld()) return "blocked_remote";
            }
            case OVERVOLTAGE -> {
                if (ratio > PowerKitGuard.WARN) return "blocked_overvoltage";
            }
            case UNDERVOLTAGE -> {
                if (on(Setting.UV) && ratio < 0.85) return "blocked_undervoltage";
            }
            case OVERHEAT -> {
                if (h.getTemperatureC() >= h.overheatCelsius() * 0.8) return "blocked_overheat";
            }
            default -> {
            }
        }
        trip = Cause.NONE;
        tripValue = 0f;
        lineTripped = false;
        ovTicks = uvTicks = lineOverTicks = 0;
        record(Cause.RESET, 0, now);
        return null;
    }

    public void resetMeter(long now) {
        whIntake = whMv = whLv = whLine = 0.0;
        peakWatts = 0f;
        meterSince = now;
    }

    // --- goggles -------------------------------------------------------------------------

    private static final String GK = "createinteroperable.goggle.power_kit.";

    /** Trip / breaker / shedding headlines (always), explanations while sneaking. */
    public void appendGoggle(List<net.minecraft.network.chat.Component> tooltip, boolean sneaking) {
        if (tripped()) {
            com.simibubi.create.foundation.utility.CreateLang.builder()
                    .add(net.minecraft.network.chat.Component.translatable(GK + "relay_tripped_short",
                                    com.cio.createinteroperable.Lang.component("powerkit.cause." + trip.key()))
                            .withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD))
                    .forGoggles(tooltip, 1);
            if (sneaking) {
                com.cio.createinteroperable.ui.GoggleText.wrapped(tooltip,
                        net.minecraft.network.chat.Component.translatable(GK + "relay_tripped"), net.minecraft.ChatFormatting.RED, 1);
            }
        }
        if (lineTripped) {
            com.simibubi.create.foundation.utility.CreateLang.builder()
                    .add(net.minecraft.network.chat.Component.translatable(GK + "line_breaker_short")
                            .withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD))
                    .forGoggles(tooltip, 1);
        }
        if (shedLine || shedMv) {
            com.simibubi.create.foundation.utility.CreateLang.builder()
                    .add(net.minecraft.network.chat.Component.translatable(GK + (shedMv ? "shedding_120_short" : "shedding_line_short"))
                            .withStyle(net.minecraft.ChatFormatting.GOLD))
                    .forGoggles(tooltip, 1);
        }
    }

    // --- NBT (all synced; small) -------------------------------------------------------

    public void write(CompoundTag root) {
        CompoundTag tag = new CompoundTag();
        for (Setting s : Setting.values()) {
            tag.putBoolean(s.name(), on(s));
        }
        tag.putString("Trip", trip.name());
        tag.putFloat("TripValue", tripValue);
        tag.putBoolean("LineTripped", lineTripped);
        tag.putBoolean("ShedLine", shedLine);
        tag.putBoolean("ShedMv", shedMv);
        tag.putFloat("ShedLineW", shedLineWatts);
        tag.putFloat("ShedMvW", shedMvWatts);
        tag.putBoolean("Mismatch", mismatch);
        tag.putDouble("WhIntake", whIntake);
        tag.putDouble("WhMv", whMv);
        tag.putDouble("WhLv", whLv);
        tag.putDouble("WhLine", whLine);
        tag.putFloat("PeakW", peakWatts);
        tag.putLong("MeterSince", meterSince);
        ListTag events = new ListTag();
        for (Event e : log) {
            CompoundTag et = new CompoundTag();
            et.putString("C", e.cause().name());
            et.putFloat("V", e.value());
            et.putLong("T", e.time());
            events.add(et);
        }
        tag.put("Log", events);
        root.put("Industrial", tag);
    }

    public void read(CompoundTag root) {
        if (!root.contains("Industrial")) {
            return;
        }
        CompoundTag tag = root.getCompound("Industrial");
        for (Setting s : Setting.values()) {
            settings[s.ordinal()] = tag.contains(s.name()) ? tag.getBoolean(s.name()) : s.byDefault;
        }
        trip = cause(tag.getString("Trip"));
        tripValue = tag.getFloat("TripValue");
        lineTripped = tag.getBoolean("LineTripped");
        shedLine = tag.getBoolean("ShedLine");
        shedMv = tag.getBoolean("ShedMv");
        shedLineWatts = tag.getFloat("ShedLineW");
        shedMvWatts = tag.getFloat("ShedMvW");
        mismatch = tag.getBoolean("Mismatch");
        whIntake = tag.getDouble("WhIntake");
        whMv = tag.getDouble("WhMv");
        whLv = tag.getDouble("WhLv");
        whLine = tag.getDouble("WhLine");
        peakWatts = tag.getFloat("PeakW");
        meterSince = tag.contains("MeterSince") ? tag.getLong("MeterSince") : -1;
        log.clear();
        for (Tag t : tag.getList("Log", Tag.TAG_COMPOUND)) {
            CompoundTag et = (CompoundTag) t;
            log.addLast(new Event(cause(et.getString("C")), et.getFloat("V"), et.getLong("T")));
        }
    }

    private static Cause cause(String name) {
        try {
            return name.isEmpty() ? Cause.NONE : Cause.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Cause.NONE;
        }
    }
}
