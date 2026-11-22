package com.cio.createinteroperable.microphone.ccee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * The Microphone in Electro Energetics' circuit: its supply pins are a constant-power load
 * of {@link MicrophoneBlockEntity#LOAD_WATTS}, sized from the last solved voltage, as the
 * Radio Telephone Interconnect's. The data pin (2) only takes a Peripheral Cable and is
 * left out of the circuit.
 */
public class MicrophoneDevice extends SimpleElectricalDevice {
    public static final int POSITIVE = 0;
    public static final int NEGATIVE = 1;
    public static final int DATA = 2;

    private static final double R_OPEN = 1.0e7;
    private static final double R_MIN = 0.5;
    /** The supply the load is sized for while the line is dead or low: the lowest rating. */
    /** Floor of the supply the constant-power load is sized from: the low-voltage centre (12 V as shipped). */
    private static final double MIN_VOLTS = com.cio.createinteroperable.grid.GridStandard.low(12.0);

    private volatile double lastVoltage = 0;

    public MicrophoneDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    public double getLastVoltage() {
        return lastVoltage;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        double volts = Math.max(MIN_VOLTS, Math.abs(lastVoltage));
        bridges.builder(pos).resistor(POSITIVE, NEGATIVE,
                Math.max(R_MIN, Math.min(R_OPEN, volts * volts / MicrophoneBlockEntity.LOAD_WATTS)));
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        double v = results.getVoltageAt(pos, POSITIVE, NEGATIVE);
        lastVoltage = Double.isFinite(v) ? v : 0;
    }

    @Override
    public void read(CompoundTag tag) {
        lastVoltage = tag.getDouble("LastVoltage");
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putDouble("LastVoltage", lastVoltage);
    }
}
