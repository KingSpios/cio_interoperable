package com.cio.createinteroperable.trafficsignal.cee;

import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.streetlight.Streetlight;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * Electro Energetics side of a signal head (the Traffic Light and the Flaresley Train Signal): a load between the + pin (node 0) and the - pin
 * (node 1) sized for {@link #RATED_VOLTS}: the controller's {@link #CONTROLLER_WATTS} plus
 * {@link #LAMP_WATTS} per lamp the block entity wants lit this tick. The data pin (node 2) is
 * only where a computer's Peripheral Cable lands; nothing flows through it.
 *
 * <p>Voltage bands (RMS, so AC and DC both work): under {@link #BROWN_VOLTS} dark; from there up
 * to {@link #FULL_VOLTS} a brownout (lamps lit but dim, {@link #effectiveness}); full from
 * {@link #FULL_VOLTS} to {@link #MAX_VOLTS}; over that the controller shuts the lamps off
 * (nothing burns). A couple of volts of hysteresis at the bottom keep a sagging supply from
 * flickering.</p>
 *
 * <p>Hung on a Utility Pole whose BASE's streetlighting pins are live, the signal runs on that
 * feed like a Streetlight: its load goes on the pole's grid ({@link PoleLighting#demand}, in
 * Streetlight-equivalents) and its own pins become a 1 M&Omega; sense tap.</p>
 */
// Voltages follow the grid standard's mains centre (GridStandard): x1 / x2 / x2.5, max 1.5x the centre.
public class TrafficSignalDevice extends SimpleElectricalDevice {
    public static final double RATED_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(120.0);
    public static final double LAMP_WATTS = 15.0;
    public static final double CONTROLLER_WATTS = 3.0;
    /** Lamps strike (dimly) from here. */
    public static final double BROWN_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(89.0);
    /** ...and stay lit down to here. */
    public static final double OFF_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(87.0);
    /** Full brightness from here (2 V under the rating, so a supply sagging a little under load is not a brownout)... */
    public static final double FULL_VOLTS = com.cio.createinteroperable.grid.GridStandard.mains(120.0) - 2.0;
    /** ...up to here; above it the lamps are switched off. */
    public static final double MAX_VOLTS = com.cio.createinteroperable.grid.GridStandard.mainsMax(330.0);
    private static final double SENSE_RESISTANCE = 1.0E6;

    private SignalHeadController be;
    private boolean powered;
    private int drawnMask;
    private int drawnLamps;
    @Nullable
    private BlockPos feedBase;

    public TrafficSignalDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }

    /** Brightness 0.5..1 through a brownout, 1 at full voltage. */
    public static double effectiveness(double volts) {
        if (volts >= FULL_VOLTS) {
            return 1.0;
        }
        double t = (volts - BROWN_VOLTS) / (FULL_VOLTS - BROWN_VOLTS);
        return 0.5 + 0.5 * Math.max(0.0, Math.min(1.0, t));
    }

    private double watts() {
        return CONTROLLER_WATTS + LAMP_WATTS * drawnLamps;
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        SignalHeadController found = blockEntity();
        drawnMask = found != null ? found.wantedLamps() : 0;
        drawnLamps = found != null ? found.lampCount(drawnMask) : 0;
        feedBase = poleFeed();
        if (feedBase != null) {
            PoleLighting.demand(level, feedBase, pos, watts() / Streetlight.RATED_POWER);
        }
        bridges.builder(pos).resistor(TrafficSignal.POSITIVE, TrafficSignal.NEGATIVE,
                feedBase == null ? RATED_VOLTS * RATED_VOLTS / watts() : SENSE_RESISTANCE);
    }

    /** The BASE of the Utility Pole behind the signal, while its streetlighting pins are live. */
    @Nullable
    private BlockPos poleFeed() {
        if (!level.isLoaded(pos)) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.hasProperty(TrafficSignal.FACING)) {
            return null;
        }
        BlockPos base = PoleLighting.baseBehind(level, pos, state.getValue(TrafficSignal.FACING));
        return base != null && PoleLighting.feedVolts(level, base) >= BROWN_VOLTS ? base : null;
    }

    @Override
    public void postTick(SimulationResults results) {
        double volts = feedBase != null ? PoleLighting.feedVolts(level, feedBase)
                : Math.abs(results.getVoltageAt(pos, TrafficSignal.POSITIVE, TrafficSignal.NEGATIVE));
        if (volts > MAX_VOLTS) {
            powered = false;
        } else if (powered ? volts < OFF_VOLTS : volts >= BROWN_VOLTS) {
            powered = !powered;
        }
        double watts = volts * volts * watts() / (RATED_VOLTS * RATED_VOLTS);
        SignalHeadController target = blockEntity();
        if (target != null) {
            target.applyOutput(powered, powered ? drawnMask : 0, powered && volts < FULL_VOLTS, volts, watts, feedBase != null);
        }
    }

    private SignalHeadController blockEntity() {
        if (be != null && be.isRemoved()) {
            be = null;
        }
        if (be == null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof SignalHeadController found) {
            be = found;
        }
        return be;
    }
}
