package com.cio.createinteroperable.trafficsignal.ccee;

import com.cio.createinteroperable.api.computer.ccee.CceeLinkApi;
import com.cio.createinteroperable.api.computer.ccee.CceeLink;
import com.cio.createinteroperable.trafficsignal.TrafficSignal;
import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity;
import com.cio.createinteroperable.trafficsignal.TrainSignalBlockEntity;

/**
 * Gives the signals their ComputerCraft peripherals through Create: Interoperable's computer links (a Peripheral
 * Cable on the data pin, {@code cee.getPeripheral(pin)}). Installed only with the ComputerCraft CEE Addon; the
 * {@code CEEPeripheralSource} side is {@code mixin.ccee.SignalPeripheralSourceMixin}.
 */
public final class SignalComputerLinks {
    private SignalComputerLinks() {
    }

    public static void install() {
        CceeLinkApi.register(be -> {
            if (be instanceof TrainSignalBlockEntity train) {
                return new CceeLink(be, new TrainSignalPeripheral(be, train), TrafficSignal.DATA);
            }
            if (be instanceof TrafficSignalBlockEntity signal) {
                return new CceeLink(be, new TrafficSignalPeripheral(be, signal), TrafficSignal.DATA);
            }
            return null;
        });
    }
}
