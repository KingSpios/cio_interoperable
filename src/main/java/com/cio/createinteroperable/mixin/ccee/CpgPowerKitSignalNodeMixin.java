package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.powerkit.PowerKitGeometry;
import com.cio.createinteroperable.powerkit.PowerKitLabels;
import com.cio.createinteroperable.powerkit.PowerKitSignalNub;
import com.cio.createinteroperable.powerkit.cpg.DebRectifierBlock;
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
 * Gives the CPG Power Kits their signal nub ({@link PowerKitSignalNub}): one
 * Electro Energetics node, {@link PowerKitSignalNub#NODE_ID}, where a Peripheral
 * Cable attaches. The Power Grid kits otherwise have no CEE side at all, so the
 * node carries only CIO's inert {@link CIODevices#SIGNAL_NUB} device. Tier 1
 * ({@code signalNubBox() == null}) gets no node. The node is registered by the
 * kit's computer link ({@code CceeLink}), as CEE only does that for its own blocks.
 */
@Mixin(DebRectifierBlock.class)
abstract class CpgPowerKitSignalNodeMixin implements ElectricalDeviceBlock<SimulatedDevice> {

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        Vec3 node = cio$signalNode(state);
        return node == null ? Map.of() : Map.of(PowerKitSignalNub.NODE_ID, node);
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == PowerKitSignalNub.NODE_ID ? cio$signalNode(state) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return PowerKitLabels.signal();
    }

    /** A 1 px nub. */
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
    private Vec3 cio$signalNode(BlockState state) {
        Vec3 centre = PowerKitSignalNub.centre(((DebRectifierBlock) (Object) this).signalNubBox());
        return centre == null ? null : PowerKitGeometry.orient(state, centre);
    }
}
