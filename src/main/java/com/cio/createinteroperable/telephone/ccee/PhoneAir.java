package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.Transmission;
import com.cio.createinteroperable.radio.station.RadioLinks;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * Radio Telephones as TeleLink stations on the air ({@link TeleLinkPhone}), both ways: a TeleLink
 * message on a phone's channel that reaches its RX antennas goes to the phone ({@link #heard},
 * a {@link com.cio.createinteroperable.radio.TransmissionHandler}); what a phone sends goes to the
 * network's receivers its TX antennas reach ({@link #send}). What else is on the phone's
 * channel (stations, other calls) it hears as a listener ({@link RadioPhones}).
 */
public final class PhoneAir {
    private static boolean warned;

    private PhoneAir() {
    }

    /** A message on the air: every Radio Telephone on its channel that it reaches takes it, if it is TeleLink. */
    public static int heard(Transmission transmission) {
        Map<?, ?> message = transmission.payload();
        AirBackend air = RadioAir.backend();
        if (air == null || !TeleLinkPhone.isTeleLink(message)) {
            return 0;
        }
        ServerLevel level = transmission.level();
        int took = 0;
        for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
            if (!(node instanceof RadioTelephoneBlockEntity phone) || phone.getLevel() != level
                    || phone.activeChannel() != transmission.channel() || !phone.canHearRadio()) {
                continue;
            }
            try {
                if (air.reach(level, transmission.rfLevel(), transmission.tx(), phone.radioLinks().rx(level)) == AirBackend.Reach.REACHED
                        && phone.teleLink().receive(message, transmission.senderId(), transmission.id())) {
                    took++;
                }
            } catch (LinkageError | RuntimeException e) {
                fail(e);
                return took;
            }
        }
        return took;
    }

    /**
     * {@code phone} transmits {@code payload} on its channel: the network's receivers it reaches
     * take it as from any other station ({@code audio}: the network's own audio). Returns how
     * many took it.
     */
    static int send(RadioTelephoneBlockEntity phone, Map<String, Object> payload, boolean audio) {
        AirBackend air = RadioAir.backend();
        if (air == null || !(phone.getLevel() instanceof ServerLevel level) || !phone.canTransmitRadio()) {
            return 0;
        }
        RadioLinks radio = phone.radioLinks();
        return air.transmit(level, phone.getBlockPos(), phone.stationId(), phone.activeChannel(), phone.txLevel(),
                radio.tx(level), radio.reach(level, phone.txLevel()), payload, audio);
    }

    private static void fail(Throwable e) {
        if (!warned) {
            warned = true;
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: Radio Telephones and computers "
                    + "no longer hear each other on the air (phone-to-phone radio calls still work)", e);
        }
    }
}
