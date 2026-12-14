package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterDevice;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * The DC to AC Inverter as a computer peripheral, type {@code cio_inverter}, cabled from its
 * data pin (the thick pin underneath). A simple one: switch it on and off, set the frequency,
 * the output voltage (0 = follow the DC input) and the phase sequence, and read what it does.
 *
 * <p>Events, on mounted computers: {@code inverter_state(name, state)} when its state changes
 * ({@code off}, {@code no_dc}, {@code reversed}, {@code overvoltage}, {@code starting},
 * {@code running}, {@code limit}, {@code tripped}, {@code syncing}, {@code grid}, {@code grid_fault})
 * and {@code inverter_trip(name)} when a short trips it.</p>
 */
final class InverterPeripheral extends CioPeripheral {

    private final InverterBlockEntity inverter;

    InverterPeripheral(SmartBlockEntity be, InverterBlockEntity inverter) {
        super(be);
        this.inverter = inverter;
    }

    @Override
    public String getType() {
        return "cio_inverter";
    }

    @LuaFunction(mainThread = true)
    public boolean isEnabled() throws LuaException {
        checkPresent();
        return inverter.isEnabled();
    }

    /** Switches it on or off; on also resets a trip. */
    @LuaFunction(mainThread = true)
    public void setEnabled(boolean on) throws LuaException {
        checkPresent();
        inverter.setEnabled(on);
    }

    @LuaFunction(mainThread = true)
    public double getFrequency() throws LuaException {
        checkPresent();
        return inverter.frequency();
    }

    /** 1-100 Hz, to 0.1 Hz. Returns the frequency it settled on. */
    @LuaFunction(mainThread = true)
    public double setFrequency(double hz) throws LuaException {
        checkPresent();
        inverter.setFrequency(hz);
        return inverter.frequency();
    }

    /** Phase-to-neutral volts the regulator holds; 0 follows the DC input. */
    @LuaFunction(mainThread = true)
    public int getVoltage() throws LuaException {
        checkPresent();
        return inverter.setpoint();
    }

    @LuaFunction(mainThread = true)
    public int setVoltage(int volts) throws LuaException {
        checkPresent();
        inverter.setSetpoint(volts);
        return inverter.setpoint();
    }

    /** "ABC" or "ACB" (L2 and L3 swapped: a three-phase motor turns the other way). */
    @LuaFunction(mainThread = true)
    public String getSequence() throws LuaException {
        checkPresent();
        return inverter.isReversed() ? "ACB" : "ABC";
    }

    @LuaFunction(mainThread = true)
    public String setSequence(String sequence) throws LuaException {
        checkPresent();
        if (!"ABC".equalsIgnoreCase(sequence) && !"ACB".equalsIgnoreCase(sequence)) {
            throw new LuaException("sequence must be \"ABC\" or \"ACB\"");
        }
        inverter.setReversed("ACB".equalsIgnoreCase(sequence));
        return getSequence();
    }

    /** The override (the switch under the panel's cover): true runs its own grid whatever else is on the output. */
    @LuaFunction(mainThread = true)
    public boolean getOverride() throws LuaException {
        checkPresent();
        return inverter.isOverride();
    }

    @LuaFunction(mainThread = true)
    public boolean setOverride(boolean on) throws LuaException {
        checkPresent();
        inverter.setOverride(on);
        return inverter.isOverride();
    }

    /** Everything at once: state, DC input, frequency, load, regulator and the three phases. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("state", inverter.state().key());
        status.put("enabled", inverter.isEnabled());
        status.put("tripped", inverter.isTripped());
        status.put("dcVolts", inverter.dcVolts());
        status.put("dcAmps", inverter.dcAmps());
        status.put("frequency", inverter.frequency());
        status.put("runningFrequency", inverter.isRunning() ? inverter.runningHz() : 0.0);
        status.put("sequence", inverter.isReversed() ? "ACB" : "ABC");
        status.put("voltage", inverter.setpoint());
        status.put("tap", inverter.tap());
        status.put("watts", inverter.acWatts());
        status.put("maxWatts", inverter.maxPower());
        status.put("phases", getPhases());
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("following", inverter.isFollowingGrid());
        grid.put("override", inverter.isOverride());
        grid.put("volts", inverter.gridVolts());
        grid.put("frequency", inverter.gridHz());
        grid.put("sequence", inverter.isGridAcb() ? "ACB" : "ABC");
        grid.put("target", inverter.gridTarget());
        grid.put("note", inverter.noteKey());
        status.put("grid", grid);
        return status;
    }

    /** Per phase (L1-L3): RMS volts to neutral, RMS volts to the next phase, RMS amps, watts and the phase angle in degrees. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getPhases() throws LuaException {
        checkPresent();
        List<Map<String, Object>> phases = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Map<String, Object> phase = new LinkedHashMap<>();
            phase.put("name", "L" + (i + 1));
            phase.put("volts", inverter.phaseVolts(i));
            // To the next phase: L1-L2, L2-L3, L3-L1.
            phase.put("lineVolts", inverter.lineVolts(i));
            phase.put("amps", inverter.phaseAmps(i));
            phase.put("watts", inverter.phaseWatts(i));
            phase.put("angle", (int) Math.round(inverter.phaseOffset(i)));
            phases.add(phase);
        }
        return phases;
    }
}
