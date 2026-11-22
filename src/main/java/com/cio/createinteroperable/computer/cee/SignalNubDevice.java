package com.cio.createinteroperable.computer.cee;

import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.SimpleElectricalDevice;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Inert CEE device behind the signal node a mixin gives the Power Grid blocks
 * computers can reach (the CPG Power Kits and the CPG Telephone, with the
 * ComputerCraft CEE Addon installed). The node only takes a Peripheral Cable,
 * so it adds no circuit component; it exists because CEE calls
 * {@code getDevice()} on every {@code DeviceBlock} it finds and fails on null
 * (the same reason as {@code PnwTerminalDevice}).
 */
public class SignalNubDevice extends SimpleElectricalDevice {
    public SignalNubDevice(Level level, BlockPos pos, DevicesSavedData deviceSD, SimulatedDeviceType<?> type) {
        super(level, pos, deviceSD, type);
    }
}
