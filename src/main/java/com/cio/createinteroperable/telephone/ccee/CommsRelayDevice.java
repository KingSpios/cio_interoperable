package com.cio.createinteroperable.telephone.ccee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * The Radio Telephone Interconnect in Electro Energetics' circuit: its supply pins are a
 * constant-power load sized from the last solved voltage, as the Radio Telephone's
 * ({@link CommsRelayBlockEntity#loadWatts}). The tap (2), the data pin (3) and the TX / RX
 * antenna pins (6 / 7) only take cables and are left out of the circuit, like every CIO
 * phone's tap.
 */
public class CommsRelayDevice extends SimpleElectricalDevice {
    public static final int POSITIVE = 0;
    public static final int NEGATIVE = 1;
    public static final int TAP = 2;
    public static final int DATA = 3;
    public static final int TX = 6;
    public static final int RX = 7;

    private static final double R_OPEN = 1.0e7;
    private static final double R_MIN = 0.5;
    /** The supply the load is sized for while the line is dead or low: the lowest rating. */
    /** Floor of the supply the constant-power load is sized from. */
    private static final double MIN_VOLTS = 12.0;

    private volatile double lastVoltage = 0;
    private volatile double loadWatts = CommsRelayBlockEntity.BASE_WATTS;

    public CommsRelayDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    public double getLastVoltage() {
        return lastVoltage;
    }

    /** Re-synced every tick by the block entity. */
    public void setLoadWatts(double watts) {
        this.loadWatts = Double.isFinite(watts) && watts > 0 ? watts : CommsRelayBlockEntity.BASE_WATTS;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        double volts = Math.max(MIN_VOLTS, Math.abs(lastVoltage));
        bridges.builder(pos).resistor(POSITIVE, NEGATIVE, Math.max(R_MIN, Math.min(R_OPEN, volts * volts / loadWatts)));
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
