package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.computer.ComputerLink;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.inverter.cee.InverterBlockEntity;
import com.cio.createinteroperable.inverter.cee.InverterDevice;
import com.cio.createinteroperable.inverter.cee.RectifierBlockEntity;
import com.cio.createinteroperable.inverter.cee.RectifierDevice;
import com.cio.createinteroperable.microphone.ccee.MicrophoneBlockEntity;
import com.cio.createinteroperable.microphone.ccee.MicrophoneDevice;
import com.cio.createinteroperable.powerkit.PowerKitComputerAccess;
import com.cio.createinteroperable.powerkit.PowerKitSignalNub;
import com.cio.createinteroperable.telephone.CioTelephone;
import com.cio.createinteroperable.trafficsignal.cee.TrafficSignal;
import com.cio.createinteroperable.trafficsignal.cee.TrafficSignalBlockEntity;
import com.cio.createinteroperable.thermal.AirconMotorBottomInfo;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;
import com.cio.createinteroperable.telephone.ccee.CommsRelayDevice;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * The ComputerCraft CEE Addon side of {@link com.cio.createinteroperable.computer.ComputerLinks}:
 * makes each block's {@link CceeLink} (installed by {@code ComputerModule}), and
 * answers the addon's {@code CEEPeripheralSource} questions for the mixins in
 * {@code mixin.ccee}, which add that interface to the Telephones, Power Kits and the DC to AC Inverter (the Radio
 * Telephone, the Radio Telephone Interconnect and the Microphone implement it themselves).
 */
public final class CceeComputerLinks {

    private CceeComputerLinks() {
    }

    /** The link for {@code be}, or null when it isn't a block computers reach. */
    @Nullable
    public static ComputerLink create(SmartBlockEntity be) {
        if (be instanceof CioTelephone phone) {
            return new CceeLink(be, new TelephonePeripheral(be, phone), TelephonePeripheral.TAP_NODE);
        }
        if (be instanceof CommsRelayBlockEntity relay) {
            return new CceeLink(be, new CommsRelayPeripheral(be, relay), CommsRelayDevice.DATA);
        }
        if (be instanceof MicrophoneBlockEntity mic) {
            return new CceeLink(be, new MicrophonePeripheral(be, mic), MicrophoneDevice.DATA);
        }
        if (be instanceof InverterBlockEntity inverter) {
            return new CceeLink(be, new InverterPeripheral(be, inverter), InverterDevice.DATA);
        }
        if (be instanceof RectifierBlockEntity rectifier) {
            return new CceeLink(be, new RectifierPeripheral(be, rectifier.rectifier()), RectifierDevice.DATA);
        }
        if (be instanceof com.cio.createinteroperable.thermal.ThermostatBlockEntity thermostat) {
            return new CceeLink(be, new ThermostatPeripheral(be, thermostat), ThermostatPeripheral.DATA_NODE);
        }
        if (be instanceof com.cio.createinteroperable.trafficsignal.cee.TrainSignalBlockEntity train) {
            return new CceeLink(be, new TrainSignalPeripheral(be, train), TrafficSignal.DATA);
        }
        if (be instanceof TrafficSignalBlockEntity signal) {
            return new CceeLink(be, new TrafficSignalPeripheral(be, signal), TrafficSignal.DATA);
        }
        if (be instanceof PowerKitComputerAccess kit) {
            return new CceeLink(be, new PowerKitPeripheral(be, kit), kit.hasSignalNub() ? PowerKitSignalNub.NODE_ID : -1);
        }
        if (be instanceof AirconMotorBottomInfo motor) {
            return new CceeLink(be, new AirconPeripheral(be, motor), AirconMotorBottomInfo.SIGNAL_NODE);
        }
        return null;
    }

    /** {@code CEEPeripheralSource.peripheral()}: the block's peripheral, server side; null otherwise. */
    @Nullable
    public static IPeripheral peripheral(BlockEntity be) {
        return ComputerLinkBehaviour.linkOf(be) instanceof CceeLink link ? link.peripheral() : null;
    }

    /** {@code CEEPeripheralSource.isPeripheralLive()}: still there and linked. */
    public static boolean isLive(BlockEntity be) {
        return !be.isRemoved() && peripheral(be) != null;
    }

    /** {@code CEEPeripheralSource.sourceName()}: the block's name. */
    public static String sourceName(BlockEntity be) {
        return be.getBlockState().getBlock().getName().getString();
    }
}
