package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.telephone.TelephoneLabels;
import com.cio.createinteroperable.telephone.TelephoneNumbers;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.cio.createinteroperable.telephone.cpg.CpgTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;

/**
 * Makes the CPG Telephone's tap pin interoperable: one Electro Energetics node at the tap,
 * id 2 like every CIO phone's CEE tap, right where the Power Grid tap terminal sits, so the
 * call line can run over either grid's wire (long distances will mostly be CEE wire). It
 * carries CIO's inert {@link CIODevices#SIGNAL_NUB} device, as the phone's power and its
 * other pins stay Power Grid. With the ComputerCraft CEE Addon the same node also takes a
 * Peripheral Cable (see {@link TelephoneLabels#ceeNode}). The call-line walk is
 * {@link CpgTelephoneTapReachMixin}.
 */
@Mixin(CpgTelephoneBlock.class)
abstract class CpgTelephoneTapNodeMixin implements ElectricalDeviceBlock<SimulatedDevice> {

    /** The tap nub's centre, as on the CEE and Interoperable phones. */
    @Unique
    private static final Vec3 CIO$TAP = new Vec3(8.0 / 16, 14.4 / 16, 13.1 / 16);
    @Unique
    private static final int CIO$TAP_NODE = 2;

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(CIO$TAP_NODE, cio$tap(state));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == CIO$TAP_NODE ? cio$tap(state) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return TelephoneLabels.ceeNode(CIO$TAP_NODE);
    }

    /** The tap is a 1 px nub. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 1.0F / 16;
    }

    @Override
    @SuppressWarnings("unchecked")
    public SimulatedDeviceType<SimulatedDevice> getDevice() {
        return (SimulatedDeviceType<SimulatedDevice>) (SimulatedDeviceType<?>) CIODevices.SIGNAL_NUB.get();
    }

    @Unique
    private static Vec3 cio$tap(BlockState state) {
        return CeeTelephoneBlock.rotateY(CIO$TAP, TelephoneNumbers.angleFor(state));
    }
}
