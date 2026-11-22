/**
 * CIO's radio: everything that goes over the air, for every kind of device, in one place. This
 * package is the API (the types every part shares) and the SPI (what a network and a device
 * family implement); the parts live in sub-packages.
 *
 * <h2>Packages</h2>
 * <ul>
 *     <li><b>{@code radio}</b>: the API and SPI. {@link com.cio.createinteroperable.radio.AirBackend}
 *     (the network), {@link com.cio.createinteroperable.radio.RadioAir} (where the network is
 *     installed and its messages handed in as {@link com.cio.createinteroperable.radio.Transmission}s),
 *     {@link com.cio.createinteroperable.radio.RadioDeviceSource} (a device family),
 *     {@link com.cio.createinteroperable.radio.RadioListener} /
 *     {@link com.cio.createinteroperable.radio.CallTransmitter} (what a family reports),
 *     {@link com.cio.createinteroperable.radio.ReceptionView} (what it reads back), and the value
 *     types: {@link com.cio.createinteroperable.radio.Antennas},
 *     {@link com.cio.createinteroperable.radio.RadioPlace},
 *     {@link com.cio.createinteroperable.radio.Selectivity},
 *     {@link com.cio.createinteroperable.radio.Reception},
 *     {@link com.cio.createinteroperable.radio.ContentKind}.</li>
 *     <li><b>{@code radio.message}</b>: the protocols, plain Java and unit-tested: what is on the air
 *     ({@code AirContent}) decoded from every format ({@code AirMessages}: the addon's typed audio,
 *     TeleLink, Microcast, call signs), the DFPWM codec, and {@code TypedAudioStream} (sound put on
 *     the air as the addon's own audio).</li>
 *     <li><b>{@code radio.reception}</b>: the engine ({@code RadioReception}): who hears what, by one
 *     set of rules for every listener (reach, selectivity, relayed copies once, a crowded channel
 *     hisses, retuned or silenced listeners stop at once), with what each station has on the air
 *     ({@code StationDirectory}) and where it comes out ({@code RadioPlayback}, the one place line
 *     quality is applied).</li>
 *     <li><b>{@code radio.station}</b>: CIO stations with antenna pins (Radio Telephone, Radio
 *     Telephone Interconnect): their antennas, their hold on a channel, links between two of them,
 *     interference ({@code RadioLinks}).</li>
 *     <li><b>{@code radio.receiver}</b>: radio receiver blocks (Beachparty's radio): one device
 *     family. The others live with their devices: {@code telephone.ccee.RadioPhones},
 *     {@code radio.ccee.ModemSpeakers}.</li>
 *     <li><b>{@code radio.ccee}</b>: the only adapter to a network, the ComputerCraft CEE Addon's:
 *     its backend, its modems' messages in and CIO stations' messages out through its own delivery,
 *     its antennas, its stand-alone speakers. Nothing else in CIO touches the addon's radio code.</li>
 *     <li><b>{@code radio.client}</b>: screens and client sounds.</li>
 * </ul>
 * Dependencies point one way: devices and the adapter depend on the API; the engine depends on
 * the API and the protocols; the API depends on nothing in its sub-packages.
 *
 * <h2>Working with the network's own audio</h2>
 * What CIO stations send goes through the addon's own delivery, so its computers, its speakers
 * and its repeaters take it as from one of its own modems; a Radio Telephone puts its side of a
 * radio call on the air as the addon's own audio. Coming the other way, a stand-alone modem's
 * speakers are CIO listeners that don't accept
 * {@link com.cio.createinteroperable.radio.ContentKind#TYPED_AUDIO}, since the addon plays that
 * there itself. As the addon carries more, the same move repeats: the device family stops
 * accepting what the addon now plays, and CIO keeps supplying only what it still lacks.
 *
 * <p>Threads: everything here runs on the server thread, except what the voice relay reads
 * (immutable snapshots, see {@code voice.VoiceCallTracker}).</p>
 */
package com.cio.createinteroperable.radio;
