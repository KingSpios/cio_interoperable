package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.CallTransmitter;
import com.cio.createinteroperable.radio.ContentKind;
import com.cio.createinteroperable.radio.RadioDeviceSource;
import com.cio.createinteroperable.radio.RadioListener;
import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.ReceptionView;
import com.cio.createinteroperable.radio.Selectivity;
import com.cio.createinteroperable.radio.message.AirMessages;
import com.cio.createinteroperable.radio.reception.RadioReception;
import com.cio.createinteroperable.radio.station.RadioLinks;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import com.cio.createinteroperable.telephone.TelephoneSoundRelay;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.HashSet;
import java.util.Set;

/**
 * Radio Telephones as one family of radio devices ({@link RadioReception}):
 * <ul>
 *     <li>a phone on an answered call with a TX antenna is on the air: listeners on its channel
 *     that it reaches hear the call ({@link CallTransmitter});</li>
 *     <li>a powered phone with an RX antenna listens to its own channel exactly
 *     ({@link Selectivity#EXACT}): an idle phone on a channel something is using plays it quietly
 *     and its visor says "Noise"; a phone on a call hears whatever else shares its channel under
 *     its call, never its own call, and takes TeleLink audio through its call, not as a listener.</li>
 * </ul>
 * A phone that changed channel (a call moved it, or it hung up) stops what it played from the old one.
 */
public final class RadioPhones implements RadioDeviceSource {
    public static final RadioPhones INSTANCE = new RadioPhones();
    /** How loud a Radio Telephone plays what else it hears on its channel. */
    private static final float LISTEN_GAIN = 0.35f;

    /** Phones that listened at the last scan. Server thread. */
    private final Set<RadioPlace> listening = new HashSet<>();

    private RadioPhones() {
    }

    @Override
    public void collect(MinecraftServer server, AirBackend air, Scan scan) {
        listening.clear();
        for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
            if (!(node instanceof RadioTelephoneBlockEntity phone) || !(phone.getLevel() instanceof ServerLevel level)) {
                continue;
            }
            RadioPlace place = RadioPlace.of(level, phone.getBlockPos());
            RadioLinks radio = phone.radioLinks();
            if (phone.isCallAnswered() && phone.canTransmitRadio()) {
                scan.transmitter(new CallTransmitter(place, phone.stationId(), phone.activeChannel(), phone.txLevel(),
                        radio.tx(level), AirMessages.cleanName(phone.getLabel())));
            }
            Antennas rx = phone.canHearRadio() ? radio.rx(level) : Antennas.NONE;
            if (!rx.isEmpty()) {
                listening.add(place);
                scan.listener(new RadioListener(place, phone.activeChannel(), Selectivity.EXACT, LISTEN_GAIN, rx,
                        phone.ownCall(), phone.isBusy() ? RadioListener.allBut(ContentKind.TELELINK_AUDIO)
                        : RadioListener.everything(), false, this));
            }
        }
    }

    /** Retuned, or stopped listening: the old channel's stations stop (a call's own audio is the call's). */
    @Override
    public void retuned(ServerLevel level, BlockPos pos) {
        TelephoneSoundRelay.stopCasts(level, pos);
    }

    /** "Noise" while a phone hears something else on its channel. */
    @Override
    public void scanned(MinecraftServer server, ReceptionView reception) {
        for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
            if (node instanceof RadioTelephoneBlockEntity phone && phone.getLevel() instanceof ServerLevel level) {
                RadioPlace place = RadioPlace.of(level, phone.getBlockPos());
                phone.setAirNoise(listening.contains(place) && reception.hearing(place));
            }
        }
    }

    @Override
    public void reset() {
        listening.clear();
    }
}
