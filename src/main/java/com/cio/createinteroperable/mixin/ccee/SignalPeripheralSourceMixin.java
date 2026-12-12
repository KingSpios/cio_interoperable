package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.api.computer.ccee.CceeLinkApi;
import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity;
import com.cio.createinteroperable.trafficsignal.TrainSignalBlockEntity;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import com.newclear.ccceaddon.lua.CEEPeripheralSource;

/**
 * Makes the signals the ComputerCraft CEE Addon's {@code CEEPeripheralSource}: what its computers find at the end
 * of a Peripheral Cable. Answered by Create: Interoperable's {@link CceeLinkApi}, like CIO's own blocks.
 */
@Mixin({TrafficSignalBlockEntity.class, TrainSignalBlockEntity.class})
abstract class SignalPeripheralSourceMixin implements CEEPeripheralSource {

    @Override
    public IPeripheral peripheral() {
        return CceeLinkApi.peripheral((BlockEntity) (Object) this);
    }

    @Override
    public boolean isPeripheralLive() {
        return CceeLinkApi.isLive((BlockEntity) (Object) this);
    }

    @Override
    public String sourceName() {
        return CceeLinkApi.sourceName((BlockEntity) (Object) this);
    }
}
