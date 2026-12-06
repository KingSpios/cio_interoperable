package com.cio.createinteroperable.radio.bling.ccee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * The Bling Radio in Electro Energetics' circuit: a constant-power load across its supply pins
 * (1 / 2), sized from the last solved voltage like the Radio Telephone's, so it draws the same
 * watts on any supply in its window. The antenna pin (0) only takes wire to antennas and is left
 * out of the circuit. On a Power Kit network the supply pins are gone ({@link RadioBlingBlock#KIT})
 * and the block entity sets the load to nothing.
 */
public class RadioBlingDevice extends SimpleElectricalDevice {
    public static final int ANTENNA = 0;
    public static final int POSITIVE = 1;
    public static final int NEGATIVE = 2;

    /** Stands in for no load: CEE's solver sees it as no real connection. */
    private static final double R_OPEN = 1.0e7;
    private static final double R_MIN = 0.5;
    /** Floor of the supply the load is sized from (the bottom of the radio's window). */
    private static final double MIN_VOLTS = 12.0;

    private volatile double lastVoltage = 0;
    /** Watts drawn; 0 = no load at all (on a Power Kit network). Set every tick by the block entity. */
    private volatile double loadWatts = RadioBlingBlockEntity.STANDBY_WATTS;

    public RadioBlingDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    public double getLastVoltage() {
        return lastVoltage;
    }

    public void setLoadWatts(double watts) {
        this.loadWatts = Double.isFinite(watts) && watts > 0 ? watts : 0;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        double watts = loadWatts;
        if (watts <= 0) {
            return; // no supply pins (Power Kit network): nothing between them to build
        }
        double volts = Math.max(MIN_VOLTS, Math.abs(lastVoltage));
        bridges.builder(pos).resistor(POSITIVE, NEGATIVE, Math.max(R_MIN, Math.min(R_OPEN, volts * volts / watts)));
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        if (loadWatts <= 0) {
            lastVoltage = 0;
            return;
        }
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
