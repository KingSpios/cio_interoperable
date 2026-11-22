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
 * The Radio Telephone in Electro Energetics' circuit. Unlike the 12 V wired phones'
 * fixed coil, its supply nubs are a constant-power load sized from the last solved
 * voltage, the way the ComputerCraft CEE Addon's Radio Modem sizes its own: the same
 * watts on a 12 V battery as on a 240 V main ({@link RadioTelephoneBlockEntity#loadWatts}).
 * The call outputs (feed 3/4, breaker 5) switch as on the CEE Telephone. The data pin
 * (2) and the TX / RX antenna pins (6 / 7) only take cables: they are left out of the
 * circuit, like every CIO phone's tap.
 */
public class RadioTelephoneDevice extends SimpleElectricalDevice {
    public static final int POSITIVE = 0;
    public static final int NEGATIVE = 1;
    public static final int DATA = 2;
    public static final int FEED_POSITIVE = 3;
    public static final int FEED_NEGATIVE = 4;
    public static final int BREAKER = 5;
    public static final int TX = 6;
    public static final int RX = 7;

    /** Near-zero pass-through resistance for a closed breaker — same convention as the Power Kit's Power Feed. */
    private static final double FEED_PASSTHROUGH_R = 0.001;
    /** Small resistance for the call breaker when closed. */
    private static final double BREAKER_R = 0.05;
    /** Stands in for an open breaker, and bounds the load: CEE's solver sees it as no real connection. */
    private static final double R_OPEN = 1.0e7;
    private static final double R_MIN = 0.5;
    /** The supply the load is sized for while the line is dead or low: the phone's lowest rating. */
    /** Floor of the supply the constant-power load is sized from. */
    private static final double MIN_VOLTS = 12.0;

    private volatile double lastVoltage = 0;
    private volatile boolean answered = false;
    private volatile double loadWatts = RadioTelephoneBlockEntity.PHONE_WATTS;

    public RadioTelephoneDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    public double getLastVoltage() {
        return lastVoltage;
    }

    /** Re-synced every tick by the block entity: closes the call outputs on the answering end. */
    public void setAnswered(boolean answered) {
        this.answered = answered;
    }

    /** Re-synced every tick by the block entity: the phone, its antennas and, while transmitting, their RF. */
    public void setLoadWatts(double watts) {
        this.loadWatts = Double.isFinite(watts) && watts > 0 ? watts : RadioTelephoneBlockEntity.PHONE_WATTS;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        var builder = bridges.builder(pos);
        double volts = Math.max(MIN_VOLTS, Math.abs(lastVoltage));
        builder.resistor(POSITIVE, NEGATIVE, Math.max(R_MIN, Math.min(R_OPEN, volts * volts / loadWatts)));

        double feedR = answered ? FEED_PASSTHROUGH_R : R_OPEN;
        builder.resistor(POSITIVE, FEED_POSITIVE, feedR);
        builder.resistor(NEGATIVE, FEED_NEGATIVE, feedR);
        builder.resistor(NEGATIVE, BREAKER, answered ? BREAKER_R : R_OPEN);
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
