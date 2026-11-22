package com.cio.createinteroperable.radio;

import org.jetbrains.annotations.Nullable;

/**
 * One side of an answered call on the air, as its {@link RadioDeviceSource} reports it at a scan:
 * the phone whose side it is, and the station that transmits it (a Radio Telephone its own side;
 * an interconnect a wired phone's). Listeners the station reaches on its channel hear the call
 * ({@link ContentKind#CALL}) the way the far phone does, through {@code telephone.TelephoneListeners}.
 *
 * <p>The station also puts the call on the network's air (voices as the network's own audio, the
 * sounds around the phone as a sound station) under {@code senderId}, for the network's receivers
 * and its repeaters; a listener that hears the call itself here skips those copies.</p>
 *
 * @param phone    the phone whose side of the call this is (what is heard around it)
 * @param senderId the id that side goes on the air under
 * @param tx       the transmitting station's antennas
 * @param label    the phone's label, shown as the station's name by receivers that hear it; null for none
 */
public record CallTransmitter(RadioPlace phone, int senderId, int channel, int rfLevel, Antennas tx, @Nullable String label) {
}
