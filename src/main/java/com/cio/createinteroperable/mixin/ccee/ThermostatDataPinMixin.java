package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.thermostat.ThermostatBlock;
import com.cio.createinteroperable.thermal.thermostat.ThermostatDial;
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
 * Gives the Thermostat's data pin (the little connector under its frame) one Electro Energetics node,
 * {@link #CIO$DATA_NODE}, where a ComputerCraft CEE Addon Peripheral Cable attaches. The node carries CIO's inert
 * {@link CIODevices#SIGNAL_NUB} device (the thermostat has no electrical side), and is registered by its computer link
 * ({@code CceeLink}), as CEE only does that for its own blocks.
 */
@Mixin(ThermostatBlock.class)
abstract class ThermostatDataPinMixin implements ElectricalDeviceBlock<SimulatedDevice> {
    @Unique
    private static final int CIO$DATA_NODE = 0;

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(CIO$DATA_NODE, cio$pin(state));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == CIO$DATA_NODE ? cio$pin(state) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Lang.component("thermostat.node.data");
    }

    /** A 2 px connector. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 2.0F / 16;
    }

    @Override
    @SuppressWarnings("unchecked")
    public SimulatedDeviceType<SimulatedDevice> getDevice() {
        return (SimulatedDeviceType<SimulatedDevice>) (SimulatedDeviceType<?>) CIODevices.SIGNAL_NUB.get();
    }

    @Unique
    private static Vec3 cio$pin(BlockState state) {
        return ThermostatDial.orient(state.getValue(ThermostatBlock.FACING), ThermostatDial.PIN_NODE);
    }
}
