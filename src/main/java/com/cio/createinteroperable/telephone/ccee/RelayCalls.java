package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.CallTransmitter;
import com.cio.createinteroperable.radio.RadioDeviceSource;
import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.message.AirMessages;
import com.cio.createinteroperable.radio.station.StationIds;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Radio Telephone Interconnects as one family of radio devices: the wired phone's side of every
 * call an interconnect carries (a radio phone's leg, a trunk) is on the air from its antennas, so
 * CIO's radios it reaches on the call's channel hear that side as they hear a radio phone's own
 * ({@link CallTransmitter}). Interconnects don't listen as radios.
 */
public final class RelayCalls implements RadioDeviceSource {
    public static final RelayCalls INSTANCE = new RelayCalls();

    private RelayCalls() {
    }

    @Override
    public void collect(MinecraftServer server, AirBackend air, Scan scan) {
        for (CommsRelayBlockEntity relay : CommsRelays.loaded()) {
            if (!(relay.getLevel() instanceof ServerLevel level) || relay.isRemoved() || !relay.transmitting()) {
                continue;
            }
            Antennas tx = relay.radioLinks().tx(level);
            for (CommsRelayBlockEntity.WiredSide side : relay.wiredSides()) {
                TelephoneNode phone = TelephoneRegistry.get(level, side.phone());
                if (phone != null && phone.isCallAnswered()) {
                    scan.transmitter(new CallTransmitter(RadioPlace.of(level, side.phone()), StationIds.of(side.phone()),
                            side.channel(), relay.txLevel(), tx, AirMessages.cleanName(phone.getLabel())));
                }
            }
        }
    }
}
