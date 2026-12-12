package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.grid.Pool;
import com.cio.createinteroperable.powerkit.IndustrialControls;
import com.cio.createinteroperable.powerkit.PowerKitGuard;
import com.cio.createinteroperable.powerkit.PowerKitComputerAccess;
import com.cio.createinteroperable.powerkit.PowerKitControls;
import com.cio.createinteroperable.powerkit.PowerKitLabels;
import com.cio.createinteroperable.powerkit.PowerKitPanel;
import com.cio.createinteroperable.powerkit.PowerKitSwitch;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * A Tier 2&ndash;4 Power Kit (either grid) as a computer peripheral, type
 * {@code cio_power_kit}, cabled from its signal nub. Reads everything the goggles
 * and viewer plates show (intake, usage, each rail's load / voltage / caps /
 * faults, temperature, the fault fuse) and drives the kit: on / off (the tier 2
 * slide switch, tier 3 E-Stop or tier 4 main lever, exactly as a player would),
 * the intake tap and, on tier 4, every control-panel lever.
 *
 * <p>Rails are named {@code "12v"} (the regulated 12 V pool) and {@code "120v"} (the
 * 120 V pool); {@code "lv"} / {@code "mv"} work too. Levers: {@code "main"},
 * {@code "line"} (the Line Outlet; the old name {@code "hv"} still works),
 * {@code "120v"} / {@code "mv"}, {@code "12v"} / {@code "lv"}, each at a step from
 * 0 (full power) to 5 (off), 20 % less power per step.</p>
 *
 * <p>The Line Outlet (tiers 3&ndash;4) is a regulated outlet with its own voltage:
 * fixed 240 V on tier 3, 120 V / 240 V / 1 kV on tier 4. It replaced the old HV
 * pass-through, so {@code getHvFeedWatts} and the status key {@code hvFeedWatts}
 * remain as aliases of the Line Outlet's watts for older programs.</p>
 *
 * <p>Events, on mounted computers: {@code power_kit_state(name, on, powered)} when
 * the kit is switched, gains or loses its intake, or a rail faults or recovers;
 * {@code power_kit_trip(name, cause)} when a tier 4 relay trips (cause = "overvoltage",
 * "undervoltage", "overload", "overheat", "remote") and {@code power_kit_trip(name, "reset")}
 * when it is reset.</p>
 *
 * <p>Every tier reports intake overvoltage ({@code getOvervoltage}); tier 4 adds the
 * protection relay, auto tap, load shedding, derate, the Line Outlet breaker, the energy
 * meter and the trip log ({@code getProtection} / {@code setProtection} / {@code resetRelay} /
 * {@code getMeter} / {@code resetMeter} / {@code getTripLog}).</p>
 */
final class PowerKitPeripheral extends CioPeripheral {

    private static final int STATE_CHECK_TICKS = 10;

    private final PowerKitComputerAccess kit;
    private int ticks;
    private long lastState = -1;
    private IndustrialControls.Cause lastTrip;

    PowerKitPeripheral(SmartBlockEntity be, PowerKitComputerAccess kit) {
        super(be);
        this.kit = kit;
    }

    @Override
    public String getType() {
        return "cio_power_kit";
    }

    @Override
    protected void serverTick() {
        if (++ticks % STATE_CHECK_TICKS != 0) {
            return;
        }
        long state = (kit.isSwitchedOff() ? 0 : 1)
                | (kit.isPowered() ? 2 : 0)
                | (kit.isRailFaulted(Pool.LV) ? 4 : 0)
                | (kit.isRailFaulted(Pool.MV) ? 8 : 0)
                | (kit.sourceRailLive(Pool.LV) ? 16 : 0)
                | (kit.sourceRailLive(Pool.MV) ? 32 : 0);
        if (lastState >= 0 && state != lastState) {
            queue("power_kit_state", !kit.isSwitchedOff(), kit.isPowered());
        }
        lastState = state;
        IndustrialControls ic = kit.industrial();
        if (ic != null) {
            IndustrialControls.Cause trip = ic.tripCause();
            if (lastTrip != null && trip != lastTrip) {
                queue("power_kit_trip", trip == IndustrialControls.Cause.NONE ? "reset" : trip.key());
            }
            lastTrip = trip;
        }
    }

    // --- identity ---------------------------------------------------------

    /** 2 (Domestic), 3 (Commercial) or 4 (Industrial). */
    @LuaFunction(mainThread = true)
    public int getTier() throws LuaException {
        checkPresent();
        return kit.kitTier();
    }

    /** "cpg" or "cee". */
    @LuaFunction(mainThread = true)
    public String getGrid() throws LuaException {
        checkPresent();
        return kit.kitGrid();
    }

    /** The kit's name, as its item reads. */
    @LuaFunction(mainThread = true)
    public String getName() throws LuaException {
        checkPresent();
        return be.getBlockState().getBlock().getName().getString();
    }

    // --- on / off ---------------------------------------------------------

    /** False while the master switch (or the tier 4 main lever) is off. */
    @LuaFunction(mainThread = true)
    public boolean isOn() throws LuaException {
        checkPresent();
        return !kit.isSwitchedOff();
    }

    /**
     * Throws the master switch (tiers 2 / 3) or the main lever (tier 4: on = full
     * power, unless it already is somewhere above off). Returns whether anything moved.
     */
    @LuaFunction(mainThread = true)
    public boolean setOn(boolean on) throws LuaException {
        checkPresent();
        Level level = be.getLevel();
        BlockState state = be.getBlockState();
        if (state.hasProperty(PowerKitSwitch.ENABLED)) {
            if (state.getValue(PowerKitSwitch.ENABLED) == on) {
                return false;
            }
            level.setBlock(be.getBlockPos(), state.setValue(PowerKitSwitch.ENABLED, on), Block.UPDATE_ALL);
            level.playSound(null, be.getBlockPos(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, on ? 0.6f : 0.5f);
            return true;
        }
        PowerKitControls controls = kit.controls();
        boolean isOff = controls.step(PowerKitControls.Lever.MAIN) >= PowerKitControls.OFF_STEP;
        if (on == !isOff) {
            return false;
        }
        return moveLever(PowerKitControls.Lever.MAIN, on ? 0 : PowerKitControls.OFF_STEP);
    }

    /** True while the intake or a rail is delivering voltage (a switched-off kit with a live intake counts). */
    @LuaFunction(mainThread = true)
    public boolean isPowered() throws LuaException {
        checkPresent();
        return kit.isPowered();
    }

    // --- intake -------------------------------------------------------------

    @LuaFunction(mainThread = true)
    public double getIntakeVoltage() throws LuaException {
        checkPresent();
        return kit.intakeVoltage();
    }

    /** The selected intake tap: its index (from 1), label (e.g. "240V") and nominal volts. */
    @LuaFunction(mainThread = true)
    public MethodResult getIntakeTap() throws LuaException {
        checkPresent();
        int index = kit.modeIndex();
        double volts = kit.intakeModeVolts(index);
        return MethodResult.of(index + 1, PowerKitLabels.volts(volts), volts);
    }

    /** Every intake tap, in slider order: {@code {label=, volts=}} each. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getIntakeTaps() throws LuaException {
        checkPresent();
        List<Map<String, Object>> taps = new ArrayList<>();
        for (int i = 0; i < kit.intakeModeCount(); i++) {
            Map<String, Object> tap = new LinkedHashMap<>();
            tap.put("label", PowerKitLabels.volts(kit.intakeModeVolts(i)));
            tap.put("volts", kit.intakeModeVolts(i));
            taps.add(tap);
        }
        return taps;
    }

    /** Moves the intake tap slider to tap {@code index} (from 1). Returns whether it moved. */
    @LuaFunction(mainThread = true)
    public boolean setIntakeTap(int index) throws LuaException {
        checkPresent();
        if (index < 1 || index > kit.intakeModeCount()) {
            throw new LuaException("Tap must be 1 to " + kit.intakeModeCount());
        }
        if (kit.modeIndex() == index - 1) {
            return false;
        }
        kit.setModeIndex(index - 1);
        return true;
    }

    // --- readouts -----------------------------------------------------------

    /** Total watts drawn, every rail and the Power Feeds together. */
    @LuaFunction(mainThread = true)
    public double getUsage() throws LuaException {
        checkPresent();
        return kit.getTotalUsageWatts();
    }

    /**
     * One rail ("12v" or "120v"): {@code watts}, {@code voltage}, {@code softCap} and
     * {@code hardCap} (W), {@code load} (watts / softCap), {@code live},
     * {@code faulted} and {@code appliances} (linked furniture appliances).
     */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getRail(String name) throws LuaException {
        checkPresent();
        return rail(pool(name));
    }

    /** Both rails, keyed "12v" and "120v". */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getRails() throws LuaException {
        checkPresent();
        return rails();
    }

    /** Watts out of the Line Outlet; 0 on tier 2, which has none. */
    @LuaFunction(mainThread = true)
    public double getLineOutletWatts() throws LuaException {
        checkPresent();
        return kit.getLineFeedWatts();
    }

    /** Old name of {@link #getLineOutletWatts} (the Line Outlet replaced the HV pass-through). */
    @LuaFunction(mainThread = true)
    public double getHvFeedWatts() throws LuaException {
        return getLineOutletWatts();
    }

    // --- Line Outlet --------------------------------------------------------

    /** The Line Outlet's voltage: index (from 1), label (e.g. "240V") and volts. Errors on tier 2, which has none. */
    @LuaFunction(mainThread = true)
    public MethodResult getLineOutlet() throws LuaException {
        checkPresent();
        requireLineOutlet();
        int index = kit.lineVoltsIndex();
        double volts = kit.lineVoltsAt(index);
        return MethodResult.of(index + 1, PowerKitLabels.volts(volts), volts);
    }

    /** Every voltage the Line Outlet offers: {@code {label=, volts=}} each (one on tier 3, where it is fixed). */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getLineOutletVoltages() throws LuaException {
        checkPresent();
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < kit.lineVoltsCount(); i++) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("label", PowerKitLabels.volts(kit.lineVoltsAt(i)));
            entry.put("volts", kit.lineVoltsAt(i));
            list.add(entry);
        }
        return list;
    }

    /** Picks the Line Outlet's voltage {@code index} (from 1). Tier 4 only. Returns whether it changed. */
    @LuaFunction(mainThread = true)
    public boolean setLineOutletVoltage(int index) throws LuaException {
        checkPresent();
        requireLineOutlet();
        if (kit.lineVoltsCount() < 2) {
            throw new LuaException("This kit's Line Outlet voltage is fixed");
        }
        if (index < 1 || index > kit.lineVoltsCount()) {
            throw new LuaException("Voltage must be 1 to " + kit.lineVoltsCount());
        }
        if (kit.lineVoltsIndex() == index - 1) {
            return false;
        }
        kit.setLineVoltsIndex(index - 1);
        return true;
    }

    /** Core temperature, °C. */
    @LuaFunction(mainThread = true)
    public double getTemperature() throws LuaException {
        checkPresent();
        return kit.getTemperatureC();
    }

    /** Where the kit detonates unless cooled, °C. */
    @LuaFunction(mainThread = true)
    public double getOverheatTemperature() throws LuaException {
        checkPresent();
        return kit.overheatCelsius();
    }

    /** 0 to 1: how far an overloaded rail's fuse has burned toward detonation. */
    @LuaFunction(mainThread = true)
    public double getFaultProgress() throws LuaException {
        checkPresent();
        return kit.getFaultProgress();
    }

    // --- tier 4 levers --------------------------------------------------------

    /** True on tier 4, the only kit with control-panel levers. */
    @LuaFunction(mainThread = true)
    public boolean hasLevers() throws LuaException {
        checkPresent();
        return hasPanel();
    }

    /** Every lever's step, 0 (full) to 5 (off): {@code {main=, line=, ["120v"]=, ["12v"]=}} (plus {@code hv=}, the old name of line). Tier 4 only. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getLevers() throws LuaException {
        checkPresent();
        requirePanel();
        return levers();
    }

    /** Sets lever {@code name} to {@code step} (0 full power ... 5 off). Tier 4 only. Returns whether it moved. */
    @LuaFunction(mainThread = true)
    public boolean setLever(String name, int step) throws LuaException {
        checkPresent();
        requirePanel();
        if (step < 0 || step > PowerKitControls.OFF_STEP) {
            throw new LuaException("Step must be 0 (full power) to " + PowerKitControls.OFF_STEP + " (off)");
        }
        return moveLever(lever(name), step);
    }

    // --- overvoltage (every tier) ---------------------------------------------

    /**
     * The intake against its tap: {@code {ratio=, band=, stress=, voltage=, tapVoltage=}}. Band is
     * "normal" (up to 110 %), "warn" (to 130 %: running hot), "unregulated" (to 200 %: outlets rise,
     * {@code stress} 0..1 climbs to failure) or "flashover" (past 200 %: the kit explodes unless a
     * tier 4 relay trips first).
     */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getOvervoltage() throws LuaException {
        checkPresent();
        return overvoltage();
    }

    // --- tier 4 protection / management ---------------------------------------

    /**
     * Relay and management state (tier 4): {@code tripped}, {@code cause}, {@code tripValue},
     * {@code lineBreakerOpen}, {@code shedLine}, {@code shed120v}, {@code tapMismatch} and the
     * settings {@code ov, uv, oc, ot, auto_tap, shed, derate} (booleans).
     */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getProtection() throws LuaException {
        checkPresent();
        return protection(requireIndustrial());
    }

    /** Turns a setting on or off (tier 4): "ov", "uv", "oc", "ot", "auto_tap", "shed", "derate". Returns whether it changed. */
    @LuaFunction(mainThread = true)
    public boolean setProtection(String name, boolean on) throws LuaException {
        checkPresent();
        IndustrialControls ic = requireIndustrial();
        IndustrialControls.Setting setting = null;
        for (IndustrialControls.Setting s : IndustrialControls.Setting.values()) {
            if (s.key().equalsIgnoreCase(name)) {
                setting = s;
            }
        }
        if (setting == null) {
            throw new LuaException("Unknown setting '" + name + "' (ov, uv, oc, ot, auto_tap, shed, derate)");
        }
        boolean changed = ic.set(setting, on);
        if (changed) {
            kit.controlsChanged();
        }
        return changed;
    }

    /**
     * The RESET button (tier 4): clears a relay trip and the Line Outlet breaker once the cause is
     * gone. Returns true, or false and why not ("nothing_to_reset", "blocked_remote",
     * "blocked_overvoltage", "blocked_undervoltage", "blocked_overheat").
     */
    @LuaFunction(mainThread = true)
    public MethodResult resetRelay() throws LuaException {
        checkPresent();
        IndustrialControls ic = requireIndustrial();
        String blocked = ic.reset(kit.industrialHost(), be.getLevel().getGameTime());
        kit.controlsChanged();
        return blocked == null ? MethodResult.of(true) : MethodResult.of(false, blocked);
    }

    /** Energy meter (tier 4), kWh per set + peak kW: {@code {intake=, ["120v"]=, ["12v"]=, line=, peak=, seconds=}}. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getMeter() throws LuaException {
        checkPresent();
        IndustrialControls ic = requireIndustrial();
        Map<String, Object> meter = new LinkedHashMap<>();
        meter.put("intake", ic.whIntake() / 1000.0);
        meter.put("120v", ic.whMv() / 1000.0);
        meter.put("12v", ic.whLv() / 1000.0);
        meter.put("line", ic.whLine() / 1000.0);
        meter.put("peak", ic.peakWatts() / 1000.0);
        meter.put("seconds", ic.meterSince() < 0 ? 0.0 : (be.getLevel().getGameTime() - ic.meterSince()) / 20.0);
        return meter;
    }

    /** Zeroes the energy meter (tier 4). */
    @LuaFunction(mainThread = true)
    public void resetMeter() throws LuaException {
        checkPresent();
        requireIndustrial().resetMeter(be.getLevel().getGameTime());
        kit.controlsChanged();
    }

    /** The last trips and events, newest first: {@code {{event=, value=, secondsAgo=}, ...}} (tier 4). */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getTripLog() throws LuaException {
        checkPresent();
        IndustrialControls ic = requireIndustrial();
        long now = be.getLevel().getGameTime();
        List<Map<String, Object>> out = new ArrayList<>();
        for (IndustrialControls.Event e : ic.log()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("event", e.cause().key());
            row.put("value", (double) e.value());
            row.put("secondsAgo", (now - e.time()) / 20.0);
            out.add(row);
        }
        return out;
    }

    private Map<String, Object> overvoltage() {
        PowerKitGuard guard = kit.guard();
        double tap = kit.intakeModeVolts(kit.modeIndex());
        Map<String, Object> ov = new LinkedHashMap<>();
        ov.put("ratio", guard.ratio());
        ov.put("band", guard.band().name().toLowerCase(Locale.ROOT));
        ov.put("stress", (double) guard.stressProgress());
        ov.put("voltage", guard.ratio() * tap);
        ov.put("tapVoltage", tap);
        return ov;
    }

    private static Map<String, Object> protection(IndustrialControls ic) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("tripped", ic.tripped());
        if (ic.tripped()) {
            p.put("cause", ic.tripCause().key());
        }
        p.put("tripValue", (double) ic.tripValue());
        p.put("lineBreakerOpen", ic.lineTripped());
        p.put("shedLine", ic.shedLine());
        p.put("shed120v", ic.shedMv());
        p.put("tapMismatch", ic.mismatch());
        for (IndustrialControls.Setting s : IndustrialControls.Setting.values()) {
            p.put(s.key(), ic.on(s));
        }
        return p;
    }

    private IndustrialControls requireIndustrial() throws LuaException {
        IndustrialControls ic = kit.industrial();
        if (ic == null) {
            throw new LuaException("Only the Industrial (tier 4) kit has the protection relay and meter");
        }
        return ic;
    }

    // --- everything ---------------------------------------------------------

    /** Every reading above in one table (one tick instead of many). */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("tier", kit.kitTier());
        status.put("grid", kit.kitGrid());
        status.put("on", !kit.isSwitchedOff());
        status.put("powered", kit.isPowered());
        status.put("intakeVoltage", (double) kit.intakeVoltage());
        int tap = kit.modeIndex();
        status.put("intakeTap", tap + 1);
        status.put("intakeTapLabel", PowerKitLabels.volts(kit.intakeModeVolts(tap)));
        status.put("usage", (double) kit.getTotalUsageWatts());
        status.put("rails", rails());
        if (kit.hasLineOutlet()) {
            int line = kit.lineVoltsIndex();
            status.put("lineOutletVoltage", kit.lineVoltsAt(line));
            status.put("lineOutletLabel", PowerKitLabels.volts(kit.lineVoltsAt(line)));
        }
        status.put("lineOutletWatts", (double) kit.getLineFeedWatts());
        status.put("hvFeedWatts", (double) kit.getLineFeedWatts()); // old name, kept for older programs
        status.put("temperature", (double) kit.getTemperatureC());
        status.put("overheatTemperature", kit.overheatCelsius());
        status.put("faultProgress", (double) kit.getFaultProgress());
        if (hasPanel()) {
            status.put("levers", levers());
        }
        status.put("overvoltage", overvoltage());
        if (kit.industrial() != null) {
            status.put("protection", protection(kit.industrial()));
        }
        return status;
    }

    // --- helpers ------------------------------------------------------------

    private Map<String, Object> rails() {
        Map<String, Object> rails = new LinkedHashMap<>();
        rails.put("12v", rail(Pool.LV));
        rails.put("120v", rail(Pool.MV));
        return rails;
    }

    private Map<String, Object> rail(Pool pool) {
        Map<String, Object> rail = new LinkedHashMap<>();
        double watts = kit.totalWatts(pool);
        double soft = kit.poolSoftCapWatts(pool);
        rail.put("watts", watts);
        rail.put("voltage", (double) kit.getBusVolts(pool));
        rail.put("softCap", soft);
        rail.put("hardCap", kit.poolHardCapWatts(pool));
        rail.put("load", soft > 0 ? watts / soft : 0.0);
        rail.put("live", kit.sourceRailLive(pool));
        rail.put("faulted", kit.isRailFaulted(pool));
        rail.put("appliances", kit.linkedApplianceCount(pool));
        return rail;
    }

    private Map<String, Object> levers() {
        PowerKitControls controls = kit.controls();
        Map<String, Object> levers = new LinkedHashMap<>();
        levers.put("main", controls.step(PowerKitControls.Lever.MAIN));
        levers.put("line", controls.step(PowerKitControls.Lever.LINE));
        levers.put("hv", controls.step(PowerKitControls.Lever.LINE)); // old name, kept for older programs
        levers.put("120v", controls.step(PowerKitControls.Lever.MV));
        levers.put("12v", controls.step(PowerKitControls.Lever.LV));
        return levers;
    }

    private boolean moveLever(PowerKitControls.Lever lever, int step) {
        PowerKitControls controls = kit.controls();
        int before = controls.step(lever);
        if (!controls.set(lever, step)) {
            return false;
        }
        if (be instanceof PowerKitPanel panel) {
            panel.playLeverSound(controls.step(lever) > before);
        }
        kit.controlsChanged();
        return true;
    }

    private void requireLineOutlet() throws LuaException {
        if (!kit.hasLineOutlet()) {
            throw new LuaException("Only the Commercial and Industrial kits have a Line Outlet");
        }
    }

    private boolean hasPanel() {
        return be instanceof PowerKitPanel;
    }

    private void requirePanel() throws LuaException {
        if (!hasPanel()) {
            throw new LuaException("Only the Industrial (tier 4) kit has levers");
        }
    }

    private static Pool pool(String name) throws LuaException {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "12v", "lv" -> Pool.LV;
            case "120v", "mv" -> Pool.MV;
            default -> throw new LuaException("Unknown rail '" + name + "' (use \"12v\" or \"120v\")");
        };
    }

    private static PowerKitControls.Lever lever(String name) throws LuaException {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "main" -> PowerKitControls.Lever.MAIN;
            case "line", "hv" -> PowerKitControls.Lever.LINE;
            case "120v", "mv" -> PowerKitControls.Lever.MV;
            case "12v", "lv" -> PowerKitControls.Lever.LV;
            default -> throw new LuaException("Unknown lever '" + name + "' (main, line, 120v or 12v)");
        };
    }
}
