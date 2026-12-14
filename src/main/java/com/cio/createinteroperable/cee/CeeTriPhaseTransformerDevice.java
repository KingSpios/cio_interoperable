package com.cio.createinteroperable.cee;

import com.george_vi.electroenergetics.content.transmission_distribution.transformer.TransformerBehaviour;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDevice;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.simulation.BridgeCollector;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * Electro Energetics side of the Three-Phase Pole Transformer: three of CEE's own Transformer
 * windings ({@link TransformerBehaviour}, the same coupled ideal ratio with 0.1 ohm on each side)
 * wound <b>delta - star</b> (Dyn), as distribution transformers are:
 * <ul>
 *   <li>primary winding {@code k} between line {@code k} and line {@code k+1} in (nodes 0, 1, 2),</li>
 *   <li>secondary winding {@code k} between line {@code k} out (nodes 3, 4, 5) and the neutral (node 6).</li>
 * </ul>
 * A delta primary needs no neutral of its own and carries an unbalanced load on the star side
 * (one phase loaded alone) without the star point drifting, which a star - star bank with no
 * primary neutral could not do.
 *
 * <p><b>Ratio.</b> The slider is CEE's own primary : secondary table, read as line-to-line voltage
 * in : line-to-line voltage out, so 1 / 1 gives the same voltages out as in (with the delta - star
 * bank's 30 degree shift). Each winding is therefore wound {@code ratio * sqrt(3)} : 1, a line-to-line
 * voltage on its primary and a line-to-neutral one on its secondary.</p>
 *
 * <p><b>Heat.</b> Rated {@link #maxPower} (15 or 30 kW), the Compact Transformer's way: CEE's
 * Transformer (25 kW) smokes above 62000 and burns above 76000 on its
 * {@link ElectricalDevice#updateTemp} curve, so the summed throughput of the three windings is
 * scaled by 25 kW / rating before that same curve: 15 kW smokes at ~12.4 kW and burns at
 * ~15.2 kW, 30 kW at ~24.8 kW and ~30.4 kW.</p>
 */
public class CeeTriPhaseTransformerDevice extends SimpleElectricalDevice {
    /** Nameplate rating (watts): 15 kW Compact, 30 kW large ({@link CeeTriPhaseTransformerBlock.Size}). */
    public final double maxPower;
    /** CEE's own Transformer rating, which its heat curve is tuned to. */
    private static final double CEE_TRANSFORMER_MAX_POWER = 25000.0;
    public static final int L1_IN = 0, L2_IN = 1, L3_IN = 2, L1_OUT = 3, L2_OUT = 4, L3_OUT = 5, NEUTRAL = 6;
    /** Internal winding nodes start here (two per winding); never wireable, never in the block's node map. */
    private static final int INTERNAL = 10;
    static final double SQRT3 = Math.sqrt(3.0);

    public TransformerBehaviour.TransformerBehaviourDataHolder[] windings = newWindings();
    public float temp;
    /** Line-to-line in : line-to-line out (the slider's value). */
    public double ratio = 1.0;
    private CeeTriPhaseTransformerBlockEntity be;

    public CeeTriPhaseTransformerDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type,
                                        double maxPower) {
        super(level, pos, deviceSD, type);
        this.maxPower = maxPower;
    }

    static TransformerBehaviour.TransformerBehaviourDataHolder[] newWindings() {
        return new TransformerBehaviour.TransformerBehaviourDataHolder[]{
                new TransformerBehaviour.TransformerBehaviourDataHolder(),
                new TransformerBehaviour.TransformerBehaviourDataHolder(),
                new TransformerBehaviour.TransformerBehaviourDataHolder()};
    }

    /**
     * Winding {@code k} in {@link TransformerBehaviour}'s node order: primary +, primary -,
     * secondary +, secondary -, then its two internal nodes.
     */
    static InWorldNode[] windingNodes(BlockPos pos, int k) {
        return new InWorldNode[]{
                new InWorldNode(L1_IN + k, pos),
                new InWorldNode(L1_IN + (k + 1) % 3, pos),
                new InWorldNode(L1_OUT + k, pos),
                new InWorldNode(NEUTRAL, pos),
                new InWorldNode(INTERNAL + 2 * k, pos),
                new InWorldNode(INTERNAL + 2 * k + 1, pos)};
    }

    /** The three windings, as {@link #preTick} adds them (also used off-line by the solver test). */
    static void stamp(BridgeCollector bridges, BlockPos pos, double ratio,
                      TransformerBehaviour.TransformerBehaviourDataHolder[] windings) {
        double turns = (ratio <= 0.0 ? 1.0 : ratio) * SQRT3;
        for (int k = 0; k < 3; k++) {
            TransformerBehaviour.preTick(windingNodes(pos, k), turns, pos, bridges, windings[k]);
        }
    }

    @Override
    public void preTick(BridgeCollector bridges) {
        stamp(bridges, pos, ratio, windings);
    }

    @Override
    public void postTick(SimulationResults results) {
        double power = 0.0;
        double[] lineIn = new double[3], phaseOut = new double[3], lineOut = new double[3];
        for (int k = 0; k < 3; k++) {
            power += Math.abs(TransformerBehaviour.postTick(windingNodes(pos, k), results, windings[k]));
            lineIn[k] = Math.abs(windings[k].lastPrimaryVoltage);
            phaseOut[k] = Math.abs(windings[k].lastSecondaryVoltage);
            lineOut[k] = Math.abs(results.getVoltageAt(new InWorldNode(L1_OUT + k, pos), new InWorldNode(L1_OUT + (k + 1) % 3, pos)));
        }
        double heatPower = power * (CEE_TRANSFORMER_MAX_POWER / maxPower);
        temp = ElectricalDevice.updateTemp(temp, (float) Math.min(70000.0, heatPower) / 10.0F);

        if (be == null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CeeTriPhaseTransformerBlockEntity found) {
            be = found;
        }
        if (be != null) {
            if (be.isRemoved()) {
                be = null;
            } else if (level.isLoaded(pos)) { // a cached BE outlives its chunk's unload
                be.setReadings(power, lineIn, phaseOut, lineOut, temp);
            }
        }

        // CEE's Transformer thresholds: smoke at 62000, burns (fire) at 76000.
        ElectricalDevice.handleTemp(level, pos, deviceSD, temp, 62000.0F, 76000.0F);
    }

    @Override
    public void read(CompoundTag tag) {
        temp = tag.getFloat("Temp");
        ratio = tag.contains("Ratio") ? tag.getDouble("Ratio") : 1.0;
        windings = newWindings();
        for (int k = 0; k < 3; k++) {
            if (tag.contains("Winding" + k)) {
                windings[k] = new TransformerBehaviour.TransformerBehaviourDataHolder(tag.getCompound("Winding" + k));
            }
        }
    }

    @Override
    public void write(CompoundTag tag) {
        tag.putFloat("Temp", temp);
        tag.putDouble("Ratio", ratio);
        for (int k = 0; k < 3; k++) {
            tag.put("Winding" + k, windings[k].write());
        }
    }
}
