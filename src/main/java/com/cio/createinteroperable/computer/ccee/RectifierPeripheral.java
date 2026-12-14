package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.inverter.cee.RectifierState;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * The CEE Rectifier as a computer peripheral, type {@code cio_rectifier}, cabled from its data
 * pin. Switch it on and off, set the DC output voltage (0 = unregulated) and read what it does.
 *
 * <p>Events, on mounted computers: {@code rectifier_state(name, state)} when its state changes
 * ({@code off}, {@code no_ac}, {@code overvoltage}, {@code phase_loss}, {@code no_sync},
 * {@code starting}, {@code running}, {@code limit}, {@code tripped}) and
 * {@code rectifier_trip(name)} when a fault latches ({@code getStatus().fault} says which).</p>
 */
final class RectifierPeripheral extends CioPeripheral {

    private final RectifierState rectifier;

    RectifierPeripheral(SmartBlockEntity be, RectifierState rectifier) {
        super(be);
        this.rectifier = rectifier;
    }

    @Override
    public String getType() {
        return "cio_rectifier";
    }

    @LuaFunction(mainThread = true)
    public boolean isEnabled() throws LuaException {
        checkPresent();
        return rectifier.isEnabled();
    }

    @LuaFunction(mainThread = true)
    public void setEnabled(boolean on) throws LuaException {
        checkPresent();
        rectifier.setEnabled(on);
    }

    /** DC volts the regulator holds; 0 follows the bridge's natural output. */
    @LuaFunction(mainThread = true)
    public int getVoltage() throws LuaException {
        checkPresent();
        return rectifier.setpoint();
    }

    @LuaFunction(mainThread = true)
    public int setVoltage(int volts) throws LuaException {
        checkPresent();
        rectifier.setSetpoint(volts);
        return rectifier.setpoint();
    }

    /** Everything at once: state, DC output, ripple, load, regulator and the three AC input phases. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("state", rectifier.state().key());
        status.put("enabled", rectifier.isEnabled());
        status.put("tripped", rectifier.isTripped());
        status.put("fault", rectifier.fault().key());
        status.put("ratedAmps", rectifier.ratedAmps());
        status.put("foldedBack", rectifier.isFoldedBack());
        status.put("dcVolts", rectifier.dcVolts());
        status.put("dcAmps", rectifier.dcAmps());
        status.put("rippleVolts", rectifier.rippleVolts());
        status.put("voltage", rectifier.setpoint());
        status.put("tap", rectifier.tap());
        status.put("watts", rectifier.dcWatts());
        status.put("maxWatts", rectifier.maxPower());
        status.put("inputWatts", rectifier.acWatts());
        status.put("naturalVolts", rectifier.dcNatural());
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("volts", rectifier.lineAvg());
        input.put("frequency", rectifier.inputHz());
        input.put("sequence", rectifier.inputHz() > 0 ? (rectifier.isInputAcb() ? "ACB" : "ABC") : "none");
        input.put("steady", !rectifier.isInputUnsteady());
        status.put("input", input);
        status.put("phases", getPhases());
        return status;
    }

    /** Per phase (L1-L3): RMS volts to neutral, RMS volts to the next phase and RMS amps, of the AC input. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getPhases() throws LuaException {
        checkPresent();
        List<Map<String, Object>> phases = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Map<String, Object> phase = new LinkedHashMap<>();
            phase.put("name", "L" + (i + 1));
            phase.put("volts", rectifier.phaseVolts(i));
            phase.put("lineVolts", rectifier.lineVolts(i));
            phase.put("amps", rectifier.phaseAmps(i));
            phases.add(phase);
        }
        return phases;
    }
}
