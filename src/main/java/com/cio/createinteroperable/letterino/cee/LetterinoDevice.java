package com.cio.createinteroperable.letterino.cee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import net.minecraft.world.level.Level;

/**
 * A Letterino in Electro Energetics' circuit: between its two pins (nodes 0 and 1) a
 * constant-power load of whatever share of the chain's draw its block entity was given (see
 * {@link LetterinoBlockEntity}), sized from the last solved voltage; a 1 M&Omega; sense tap while it
 * has no share, which keeps the voltage readable without drawing anything. The voltage is CEE's RMS
 * over its micro-ticks, so AC supplies are measured correctly.
 */
public class LetterinoDevice extends SimpleElectricalDevice {
    private static final double R_OPEN = 1.0E6;
    private static final double R_MIN = 0.5;
    /** The supply the load is sized for while the line is dead or low. */
    private static final double MIN_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(48.0);

    private LetterinoBlockEntity be;
    private volatile double lastVoltage;
    /** The load the block entity last asked for; kept while its chunk is unloaded. */
    private double lastWatts;

    public LetterinoDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        LetterinoBlockEntity found = blockEntity();
        if (found != null) { // null while the chunk is unloaded: keep drawing what it drew last
            lastWatts = found.loadWatts();
        }
        double watts = lastWatts;
        double resistance = R_OPEN;
        if (watts > 0.0) {
            double volts = Math.max(MIN_VOLTS, Math.abs(lastVoltage));
            resistance = Math.max(R_MIN, Math.min(R_OPEN, volts * volts / watts));
        }
        bridges.builder(pos).resistor(0, 1, resistance);
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        double v = Math.abs(results.getVoltageAt(pos, 0, 1));
        lastVoltage = Double.isFinite(v) ? v : 0.0;
        LetterinoBlockEntity target = blockEntity();
        if (target != null) {
            target.measured(lastVoltage);
        }
    }

    private LetterinoBlockEntity blockEntity() {
        if (be != null && be.isRemoved()) {
            be = null;
        }
        // A cached block entity outlives its chunk's unload (isRemoved stays false): never hand it work then.
        if (!level.isLoaded(pos)) {
            return null;
        }
        if (be == null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof LetterinoBlockEntity found) {
            be = found;
        }
        return be;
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
