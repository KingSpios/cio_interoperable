package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * The Aircon Motor (Power Grid or Electro Energetics twin, both {@link AirconMotorBottomInfo}) as a computer
 * peripheral, type {@code cio_aircon_motor}, cabled from its middle "Signal/Controls" pin. Same shape as
 * {@link ThermostatPeripheral}: read the unit's state, switch it or set its target.
 */
final class AirconPeripheral extends CioPeripheral {

    private final AirconMotorBottomInfo motor;

    AirconPeripheral(SmartBlockEntity be, AirconMotorBottomInfo motor) {
        super(be);
        this.motor = motor;
    }

    @Override
    public String getType() {
        return "cio_aircon_motor";
    }

    private AirconMotorUnit unit() {
        return motor.unit();
    }

    @LuaFunction(mainThread = true)
    public boolean isOn() throws LuaException {
        checkPresent();
        return unit().isOn();
    }

    @LuaFunction(mainThread = true)
    public void setOn(boolean on) throws LuaException {
        checkPresent();
        AirconMotorUnit unit = unit();
        unit.apply(on, unit.isAuto(), unit.getSetpointC(), unit.getVoltageIndex(), unit.isFahrenheit());
        sync();
    }

    @LuaFunction(mainThread = true)
    public boolean isAuto() throws LuaException {
        checkPresent();
        return unit().isAuto();
    }

    @LuaFunction(mainThread = true)
    public void setAuto(boolean auto) throws LuaException {
        checkPresent();
        AirconMotorUnit unit = unit();
        unit.apply(unit.isOn(), auto, unit.getSetpointC(), unit.getVoltageIndex(), unit.isFahrenheit());
        sync();
    }

    /** "auto", "cool" or "heat" (heat needs Heating Inverters on the line). */
    @LuaFunction(mainThread = true)
    public String getMode() throws LuaException {
        checkPresent();
        return unit().getMode().name().toLowerCase(Locale.ROOT);
    }

    @LuaFunction(mainThread = true)
    public void setMode(String mode) throws LuaException {
        checkPresent();
        AirconMotorUnit.Mode picked;
        try {
            picked = AirconMotorUnit.Mode.valueOf(mode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new LuaException("mode must be \"auto\", \"cool\" or \"heat\"");
        }
        AirconMotorUnit unit = unit();
        unit.apply(unit.isOn(), picked, unit.getSetpointC(), unit.getVoltageIndex(), unit.isFahrenheit(), unit.isSupplyEast());
        sync();
    }

    /** The line: motors, heating inverters, tier name and the most it can draw, W. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getLine() throws LuaException {
        checkPresent();
        AirconMotorUnit unit = unit();
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("motors", unit.motorCount());
        line.put("inverters", unit.inverterCount()); // kept for old programs: the Reversing Valves
        line.put("valves", unit.valveCount());
        line.put("ductHeatersMotorFed", unit.heatersFedByMotor());
        line.put("ductHeatersOverLimit", unit.heatersOverLimit());
        line.put("ductHeatersIndependent", unit.heatersIndependent());
        line.put("ductHeatersAllowed", unit.isAuxEnabled());
        line.put("outdoorC", (double) unit.outdoorC());
        line.put("copHeating", unit.copHeating());
        line.put("copCooling", unit.copCooling());
        line.put("tier", unit.tier());
        line.put("name", unit.title().getString());
        line.put("maxWatts", (double) unit.maxWatts());
        line.put("maxCooling", (double) unit.maxHU());
        line.put("maxHeating", (double) unit.maxHeatHU());
        line.put("supplyEast", unit.isSupplyEast());
        return line;
    }

    /** The set temperature, C. (Lua name getTarget; the Java name avoids IPeripheral#getTarget.) */
    @LuaFunction(value = "getTarget", mainThread = true)
    public double getSetpointC() throws LuaException {
        checkPresent();
        return unit().getSetpointC();
    }

    /** Sets the target, C ({@link AirconMotorUnit#MIN_SETPOINT_C}..{@link AirconMotorUnit#MAX_SETPOINT_C}). Returns what it settled on. */
    @LuaFunction(mainThread = true)
    public double setTarget(double celsius) throws LuaException {
        checkPresent();
        if (!Double.isFinite(celsius)) {
            throw new LuaException("target must be a number");
        }
        AirconMotorUnit unit = unit();
        unit.apply(unit.isOn(), unit.isAuto(), (float) celsius, unit.getVoltageIndex(), unit.isFahrenheit());
        sync();
        return unit.getSetpointC();
    }

    @LuaFunction(mainThread = true)
    public boolean isFahrenheit() throws LuaException {
        checkPresent();
        return unit().isFahrenheit();
    }

    @LuaFunction(mainThread = true)
    public void setFahrenheit(boolean fahrenheit) throws LuaException {
        checkPresent();
        AirconMotorUnit unit = unit();
        unit.apply(unit.isOn(), unit.isAuto(), unit.getSetpointC(), unit.getVoltageIndex(), fahrenheit);
        sync();
    }

    /** The current reading inside the cooled room, C (nil before the first reading). */
    @LuaFunction(mainThread = true)
    public Object getTemperature() throws LuaException {
        checkPresent();
        float c = unit().getInsideC();
        return Float.isNaN(c) ? null : (double) c;
    }

    /** The condition's name in lower case: "off", "linked", "no_power", "wrong_voltage", "pipes_joined", "purging", "idle", "idle_colder_outside", "cooling", "at_limit", "max_cool", "ventilating", "heating", "heat_struggling", "max_heat" or "no_heater". */
    @LuaFunction(mainThread = true)
    public String getCondition() throws LuaException {
        checkPresent();
        return unit().getCondition().name().toLowerCase(Locale.ROOT);
    }

    /** Everything at once: settings, the live reading, power draw and whether it's running into trouble. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        AirconMotorUnit unit = unit();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("on", unit.isOn());
        status.put("auto", unit.isAuto());
        status.put("mode", unit.getMode().name().toLowerCase(Locale.ROOT));
        status.put("heating", unit.isHeating());
        status.put("cooling", unit.isCooling());
        status.put("target", (double) unit.getSetpointC());
        status.put("temperature", nullable(unit.getInsideC()));
        status.put("fahrenheit", unit.isFahrenheit());
        status.put("ratedVolts", (double) unit.ratedVolts());
        status.put("voltage", (double) unit.getVoltage());
        status.put("watts", (double) unit.watts());
        status.put("condition", unit.getCondition().name().toLowerCase(Locale.ROOT));
        status.put("wrongVoltage", unit.isWrongVoltage());
        status.put("assembled", unit.assembled());
        return status;
    }

    private void sync() {
        be.setChanged();
        be.sendData();
    }

    private static Object nullable(float value) {
        return Float.isNaN(value) ? null : (double) value;
    }
}
