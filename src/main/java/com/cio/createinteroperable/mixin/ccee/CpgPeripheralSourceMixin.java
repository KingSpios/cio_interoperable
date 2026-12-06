package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.cio.createinteroperable.powerkit.cpg.PowerKitTier3BlockEntity;
import com.cio.createinteroperable.telephone.cpg.CpgTelephoneBlockEntity;
import com.cio.createinteroperable.telephone.interop.TelephoneBlockEntity;
import com.cio.createinteroperable.thermal.aircon.cpg.AirconMotorBottomBlockEntity;
import com.newclear.ccceaddon.lua.CEEPeripheralSource;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The Power Grid twin of {@link CeePeripheralSourceMixin}: the CPG and Interoperable
 * Telephones, the CPG Tier 2&ndash;4 Power Kits and the CPG Aircon Motor as the addon's
 * {@code CEEPeripheralSource}. The CPG blocks' cable node itself comes from
 * {@link CpgPowerKitSignalNodeMixin} / {@code CpgTelephoneTapNodeMixin} / {@link CpgAirconSignalNodeMixin}; the
 * Interoperable phone already has its CEE tap.
 */
@Mixin({CpgTelephoneBlockEntity.class, TelephoneBlockEntity.class, PowerKitTier3BlockEntity.class,
        AirconMotorBottomBlockEntity.class})
abstract class CpgPeripheralSourceMixin implements CEEPeripheralSource {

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
