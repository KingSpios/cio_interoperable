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
 * The Electro Energetics half of the CEE Grid-Coupling Rectifier: the CEE Rectifier's AC input
 * (three load resistors, phase to an internal star point, sized from the DC power delivered;
 * see {@link RectifierCore}) with no DC pins of its own. Its DC goes out on Power Grid terminals:
 * the block entity drives a Power Grid voltage source from {@link RectifierCore#emf} and hands back
 * the volts it measured there ({@link #powerGridVolts}) and the watts it delivered
 * ({@link RectifierCore#externalWatts}), a tick late, as CIO's other Power Grid bridges do.
 *
 * <p>Node ids match {@link RectifierDevice}'s (L1-L3 = 3-5) so the case's pins mean the same.
 * The star point is internal (never wireable): the case's middle bottom pin is unwired here.</p>
 */
public class CouplingRectifierDevice extends SimpleElectricalDevice {
    public static final int L1 = RectifierDevice.L1, L2 = RectifierDevice.L2, L3 = RectifierDevice.L3;
    static final int[] PHASES = {L1, L2, L3};
    private static final int STAR = 10;
    public static final double MAX_POWER = RectifierDevice.CEE_MAX_POWER;

    public final RectifierCore core = new RectifierCore(MAX_POWER, RectifierCore.MAX_LINE);
    /** DC+ minus DC- on the Power Grid side, set by the block entity every Power Grid tick. */
    public volatile double powerGridVolts;
    private int microTicks = 1;

    public CouplingRectifierDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        super.preTick(bridges);
        microTicks = Math.max(1, bridges.microTicks());
        core.begin(microTicks);
        BridgeCollector.Builder builder = bridges.builder(pos);
        for (int i = 0; i < 3; i++) {
            builder.connect(CeeSignConvention.first(PHASES[i], STAR), CeeSignConvention.second(PHASES[i], STAR), core.loads[i]);
        }
        bridges.defaultZeroPotential(new InWorldNode(STAR, pos), 150);
    }

    @Override
    public void postTick(SimulationResults results) {
        super.postTick(results);
        core.finish(powerGridVolts, microTicks);
    }

    @Override
    public void read(CompoundTag tag) {
        core.read(tag.getDouble("DcNatural"), tag.getDouble("LineAvg"), tag.contains("Tap") ? tag.getInt("Tap") : RectifierCore.TAPS);
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putDouble("DcNatural", core.dcNatural);
        tag.putDouble("LineAvg", core.lineAvg);
        tag.putInt("Tap", core.tap());
    }
}
