package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.RectifierBlockEntity;
import com.cio.createinteroperable.powerkit.cee.CeePowerKitTier3BlockEntity;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlockEntity;
import com.cio.createinteroperable.thermal.cee.CeeAirconMotorBottomBlockEntity;
import com.newclear.ccceaddon.lua.CEEPeripheralSource;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Makes the CEE Telephone, the CEE Tier 2&ndash;4 Power Kits (the tier 2 and 4
 * entities extend the tier 3 one), the DC to AC Inverter and the CEE Aircon Motor the addon's
 * {@code CEEPeripheralSource}: what its computers find at the end of a Peripheral Cable, reached with
 * {@code cee.getPeripheral(pin)}. Everything is answered by {@link CceeComputerLinks}.
 */
@Mixin({CeeTelephoneBlockEntity.class, CeePowerKitTier3BlockEntity.class, InverterBlockEntity.class, RectifierBlockEntity.class,
        com.cio.createinteroperable.thermal.ThermostatBlockEntity.class, CeeAirconMotorBottomBlockEntity.class,
        com.cio.createinteroperable.trafficsignal.cee.TrafficSignalBlockEntity.class,
        com.cio.createinteroperable.trafficsignal.cee.TrainSignalBlockEntity.class})
abstract class CeePeripheralSourceMixin implements CEEPeripheralSource {

    @Override
    public IPeripheral peripheral() {
        return CceeComputerLinks.peripheral((BlockEntity) (Object) this);
    }

    @Override
    public boolean isPeripheralLive() {
        return CceeComputerLinks.isLive((BlockEntity) (Object) this);
    }

    @Override
    public String sourceName() {
        return CceeComputerLinks.sourceName((BlockEntity) (Object) this);
    }
}
