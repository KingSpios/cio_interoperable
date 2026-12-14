package com.cio.createinteroperable.inverter.cee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * The DC to AC Inverter in Electro Energetics' circuit. Only the wiring lives here; the physics
 * and control are {@link InverterCore} (an averaged three-phase bridge, solved off-line by the
 * inverter solver tests).
 *
 * <p>Each phase leg runs from its phase pin to Neutral (node 6, the star point, floating unless
 * a Ground Rod grounds it); the DC port runs from DC+ to DC-. Both are micro-tickers connected the
 * way round {@link CeeSignConvention} says, so they read the same on CEE 1.1 and 1.2 dev. The AC
 * and DC sides share no node (isolated, as through a 1:1 transformer). Data (node 2) only takes
 * the Peripheral Cable and stays out of the circuit.</p>
 */
public class InverterDevice extends SimpleElectricalDevice {
    public static final int DC_POSITIVE = 0;
    public static final int DC_NEGATIVE = 1;
    public static final int DATA = 2;
    public static final int L1 = 3;
    public static final int L2 = 4;
    public static final int L3 = 5;
    public static final int NEUTRAL = 6;
    static final int[] PHASES = {L1, L2, L3};

    /** The CIO Inverter's nameplate: three-phase output power at full output from 4000 V DC. */
    public static final double CIO_MAX_POWER = 15000.0;
    /** The CEE Inverter's nameplate. */
    public static final double CEE_STYLE_MAX_POWER = 20000.0;
    public static final double MIN_DC = InverterCore.MIN_DC;
    public static final double MAX_DC = InverterCore.MAX_DC;
    public static final double MIN_HZ = InverterCore.MIN_HZ;
    public static final double MAX_HZ = InverterCore.MAX_HZ;
    public static final double DEFAULT_HZ = InverterCore.DEFAULT_HZ;
    static final int TAPS = InverterCore.TAPS;

    public enum State {
        OFF, NO_DC, REVERSED, OVERVOLTAGE,
        /** DC healthy again: the one-second check before it restarts ({@link Inverting}). */
        STARTING,
        RUNNING,
        /** In current limit, or over its rated current: the AC voltage sags; it never trips on this. */
        LIMIT,
        /** A current faster than the control (a short): switch off and on to reset. */
        TRIPPED,
        /** Output open: listening for a grid before starting, or waiting after losing one. */
        SYNCING,
        /** Following a grid that another source holds, feeding it. */
        GRID,
        /** A grid is on the output that it can't join; {@link GridTie#note()} says why. */
        GRID_FAULT;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    final InverterCore core;

    public InverterDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type, double maxPower) {
        super(level, pos, deviceSD, type);
        this.core = new InverterCore(maxPower, pos.asLong());
    }

    /** The nameplate power, watts. */
    public double maxPower() {
        return core.maxPower;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        core.begin(bridges.microTicks());
        BridgeCollector.Builder builder = bridges.builder(pos);
        for (int i = 0; i < 3; i++) {
            builder.connect(CeeSignConvention.first(PHASES[i], NEUTRAL), CeeSignConvention.second(PHASES[i], NEUTRAL),
                    core.legs[i]);
        }
        builder.connect(CeeSignConvention.first(DC_POSITIVE, DC_NEGATIVE), CeeSignConvention.second(DC_POSITIVE, DC_NEGATIVE),
                core.dcPort);
        if (core.isForming()) {
            bridges.defaultZeroPotential(new InWorldNode(NEUTRAL, pos), 150);
        }
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        core.finish();
    }

    @Override
    public void read(CompoundTag tag) {
        core.read(tag.getDouble("Angle"), tag.getDouble("DcVolts"), tag.contains("Tap") ? tag.getInt("Tap") : TAPS);
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putDouble("Angle", core.angle());
        tag.putDouble("DcVolts", core.dcVolts());
        tag.putInt("Tap", core.tap());
    }
}
