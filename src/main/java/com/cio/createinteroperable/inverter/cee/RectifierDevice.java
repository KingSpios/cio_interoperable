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
 * The CEE Rectifier in Electro Energetics' circuit: three-phase AC in, DC out, the inverse of
 * {@link InverterDevice}. Only the wiring lives here; the physics and control are
 * {@link RectifierCore} (solved off-line by {@code RectifierSolveTest}).
 *
 * <p>The bridge's three AC phases from L1-L3 to the star point (node 6, the AC side's default
 * zero, which a Ground Rod may ground) and its DC side across DC+ / DC-, all micro-tickers
 * connected the way {@link CeeSignConvention} says. The two sides share no node (isolated). Data
 * (node 2) only takes the Peripheral Cable and stays out of the circuit.</p>
 */
public class RectifierDevice extends SimpleElectricalDevice {
    public static final int DC_POSITIVE = 0;
    public static final int DC_NEGATIVE = 1;
    public static final int DATA = 2;
    public static final int L1 = 3;
    public static final int L2 = 4;
    public static final int L3 = 5;
    public static final int NEUTRAL = 6;
    static final int[] PHASES = {L1, L2, L3};

    /** The CEE Rectifier's rating: the most the DC output delivers. */
    public static final double CEE_MAX_POWER = 20000.0;
    public static final double MIN_LINE = Rectifying.MIN_LINE;
    public static final double MAX_LINE = Rectifying.MAX_LINE;
    public static final int MAX_SETPOINT = 4000;
    public static final int TAPS = RectifierCore.TAPS;

    /** See {@link Rectifying} for what each means in a real converter. */
    public enum State {
        OFF, NO_AC, OVERVOLTAGE,
        /** Standby: one phase missing or far below the others. */
        PHASE_LOSS,
        /** Standby: no steady three-phase rotation to time the firing on. */
        NO_SYNC,
        /** Mains healthy again: the one-second check before it restarts. */
        STARTING,
        RUNNING,
        /** In current limit: the load wants more than the limit, the DC voltage sags. */
        LIMIT,
        /** A latched fault ({@link Rectifying.Fault}): switch off and on to reset. */
        TRIPPED;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    final RectifierCore core;
    private int microTicks = 1;

    public RectifierDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type, double maxPower) {
        super(level, pos, deviceSD, type);
        this.core = new RectifierCore(maxPower);
    }

    public double maxPower() {
        return core.maxPower;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        BridgeCollector.Builder builder = bridges.builder(pos);
        microTicks = Math.max(1, bridges.microTicks());
        core.begin(microTicks);
        for (int i = 0; i < 3; i++) {
            builder.connect(CeeSignConvention.first(PHASES[i], NEUTRAL), CeeSignConvention.second(PHASES[i], NEUTRAL),
                    core.loads[i]);
        }
        bridges.defaultZeroPotential(new InWorldNode(NEUTRAL, pos), 150);
        // The bridge's DC side: the conducting pair's EMF behind R_ON, blocked when it would conduct backwards.
        builder.connect(CeeSignConvention.first(DC_POSITIVE, DC_NEGATIVE), CeeSignConvention.second(DC_POSITIVE, DC_NEGATIVE),
                core.dcPort);
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        core.finish(0, microTicks);
    }

    @Override
    public void read(CompoundTag tag) {
        core.read(tag.getDouble("DcNatural"), tag.getDouble("LineAvg"), tag.contains("Tap") ? tag.getInt("Tap") : TAPS);
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putDouble("DcNatural", core.dcNatural);
        tag.putDouble("LineAvg", core.lineAvg);
        tag.putInt("Tap", core.tap());
    }
}
