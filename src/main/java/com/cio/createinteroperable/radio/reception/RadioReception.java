package com.cio.createinteroperable.radio.reception;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.CallTransmitter;
import com.cio.createinteroperable.radio.ContentKind;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.RadioDeviceSource;
import com.cio.createinteroperable.radio.RadioListener;
import com.cio.createinteroperable.radio.RadioPlace;
import com.cio.createinteroperable.radio.Reception;
import com.cio.createinteroperable.radio.ReceptionView;
import com.cio.createinteroperable.radio.Selectivity;
import com.cio.createinteroperable.radio.Transmission;
import com.cio.createinteroperable.radio.message.AirContent;
import com.cio.createinteroperable.radio.message.AirMessages;
import com.cio.createinteroperable.telephone.TelephoneListeners;
import com.cio.createinteroperable.voice.CallAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Who hears what on the air, for every kind of radio CIO has. Twice a second it asks every
 * {@link RadioDeviceSource} for its listeners and its phones on a call, and works out, by the
 * {@link AirBackend}'s propagation and each listener's {@link Selectivity}:
 * <ul>
 *     <li>which phones' calls each listener hears ({@link ContentKind#CALL}), published as
 *     {@link TelephoneListeners} (the sound relay and the voice relay play them), and where a
 *     speaker plays radio audio;</li>
 *     <li>and, as each message goes on the air ({@link #heard}), which listeners it reaches:
 *     what it carries ({@link AirMessages}) is played there ({@link RadioPlayback}), at that
 *     listener's {@link Reception}.</li>
 * </ul>
 *
 * <p>Rules every listener follows alike: a transmission heard twice (straight from the station
 * and again through a repeater) plays once, the first copy wins; everything on a channel is heard
 * at once, and two or more things on a listener's own channel lately make it hiss
 * ({@link #crowded}); a listener retuned or gone drops what it had ({@link RadioDeviceSource#retuned});
 * one silenced ({@link TelephoneListeners#silence}: power lost, broken) stops at once.</p>
 *
 * <p>One per server, created on first use and dropped when the server stops. Server thread.</p>
 */
public final class RadioReception implements ReceptionView {
    private static final int SCAN_EVERY_TICKS = 10;
    /** Heard nothing for this long: not hearing. */
    private static final int QUIET_TICKS = 40;
    /** Reach between a transmitter and a listener is checked again after this long. */
    private static final int REACH_TTL_TICKS = 20;
    /** A station's name stays shown this long after the last word from it. */
    private static final int NAME_HOLD_TICKS = 200;
    /** How long a transmission id is remembered, so its relayed copies are known. */
    private static final int SEEN_TTL_TICKS = 100;

    private static final List<RadioDeviceSource> SOURCES = new CopyOnWriteArrayList<>();
    @Nullable
    private static RadioReception current;

    private record ReachKey(RadioPlace listener, long origin) {
    }

    private record Cached(long tick, boolean reached) {
    }

    private record Seen(RadioPlace listener, long id) {
    }

    private record Named(String name, long tick) {
    }

    /** A sound station, as a source a listener heard (phones are their {@link RadioPlace}). */
    private record Station(int sender) {
    }

    private final MinecraftServer server;
    private List<RadioListener> active = List.of();
    private Map<RadioPlace, RadioListener> listening = Map.of();
    /** When each listener last heard anything, and anything on its own channel exactly. */
    private final Map<RadioPlace, Long> heard = new HashMap<>();
    private final Map<RadioPlace, Long> heardExact = new HashMap<>();
    /** Who each listener heard lately on its own channel. */
    private final Map<RadioPlace, Map<Object, Long>> sources = new HashMap<>();
    private final Map<RadioPlace, Named> lastName = new HashMap<>();
    /** Phones on a call each listener heard at the last decided check (kept while the backend is undecided). */
    private final Map<RadioPlace, Set<RadioPlace>> callsHeard = new HashMap<>();
    /** Where each phone on a call is, by its station id (the sender of its call's audio on the air). */
    private Map<Integer, RadioPlace> callers = Map.of();
    private final Map<ReachKey, Cached> reach = new HashMap<>();
    /** Transmissions already applied, and which each listener already played. */
    private final Map<Long, Long> applied = new HashMap<>();
    private final Map<Seen, Long> seen = new HashMap<>();
    private final StationDirectory stations = new StationDirectory();
    private final RadioPlayback playback = new RadioPlayback();
    private boolean rescan;

    private RadioReception(MinecraftServer server) {
        this.server = server;
    }

    /** {@code source}'s devices take part from now on. Mod construction. */
    public static void register(RadioDeviceSource source) {
        SOURCES.add(source);
    }

    /** This server's reception. Server thread. */
    public static RadioReception of(MinecraftServer server) {
        RadioReception reception = current;
        if (reception == null || reception.server != server) {
            reception = new RadioReception(server);
            current = reception;
        }
        return reception;
    }

    // --- events -------------------------------------------------------------------

    public static void onServerTick(ServerTickEvent.Post event) {
        RadioReception reception = of(event.getServer());
        if (event.getServer().getTickCount() % SCAN_EVERY_TICKS == 0 || reception.rescan) {
            reception.scan();
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        current = null;
        TelephoneListeners.publish(List.of(), List.of());
        SOURCES.forEach(RadioDeviceSource::reset);
    }

    /** A message on the air ({@link RadioAir#onHeard}): played wherever it is heard. Takes nothing as addressed. */
    public static int onTransmission(Transmission transmission) {
        of(transmission.level().getServer()).heard(transmission);
        return 0;
    }

    /** {@link TelephoneListeners#onSilence}: whatever played at {@code pos} stopped now. */
    public static void silenced(ServerLevel level, BlockPos pos) {
        RadioReception reception = current;
        if (reception != null) {
            RadioPlace place = RadioPlace.of(level, pos);
            reception.active = reception.active.stream().filter(l -> !l.place().equals(place)).toList();
            reception.forget(place);
        }
    }

    // --- what the device sources read ---------------------------------------------

    /** Scan on the next tick rather than the next half second (a listener was retuned). */
    public void requestScan() {
        rescan = true;
    }

    @Override
    public boolean hearing(RadioPlace place) {
        return recently(heard, place, server.getTickCount());
    }

    @Override
    @Nullable
    public String stationName(RadioPlace place) {
        Named named = lastName.get(place);
        return named != null && server.getTickCount() - named.tick() <= NAME_HOLD_TICKS ? named.name() : null;
    }

    /**
     * The antennas the listener at {@code place} hears through changed: reach is decided afresh
     * (what it still hears comes back at the next scan or message).
     */
    public void antennasChanged(RadioPlace place) {
        reach.keySet().removeIf(key -> key.listener().equals(place));
        callsHeard.remove(place);
    }

    // --- the scan -----------------------------------------------------------------

    private void scan() {
        rescan = false;
        long now = server.getTickCount();
        AirBackend air = RadioAir.backend();
        List<RadioListener> collected = new ArrayList<>();
        Map<ResourceKey<Level>, List<CallTransmitter>> calls = new HashMap<>();
        if (air != null) {
            RadioDeviceSource.Scan scan = new RadioDeviceSource.Scan() {
                @Override
                public void listener(RadioListener listener) {
                    collected.add(listener);
                }

                @Override
                public void transmitter(CallTransmitter transmitter) {
                    calls.computeIfAbsent(transmitter.phone().dimension(), k -> new ArrayList<>()).add(transmitter);
                }
            };
            for (RadioDeviceSource source : SOURCES) {
                source.collect(server, air, scan);
            }
        }
        Map<RadioPlace, RadioListener> nowListening = new LinkedHashMap<>();
        List<TelephoneListeners.Listener> callListeners = new ArrayList<>();
        List<TelephoneListeners.Speaker> speakers = new ArrayList<>();
        for (RadioListener listener : collected) {
            RadioPlace place = listener.place();
            ServerLevel level = server.getLevel(place.dimension());
            if (level == null || nowListening.putIfAbsent(place, listener) != null) {
                continue; // two feeds on one speaker: the first one plays
            }
            if (air != null && listener.accepts(ContentKind.CALL)) {
                hearCalls(level, air, listener, calls.getOrDefault(place.dimension(), List.of()), callListeners, now);
            }
            boolean hearing = recently(heard, place, now);
            if (listener.alwaysSpeaker() || hearing) {
                boolean onlyOffChannel = hearing && !recently(heardExact, place, now);
                speakers.add(new TelephoneListeners.Speaker(place.dimension(), place.pos(), onlyOffChannel || crowded(place, now)));
            }
        }
        // Retuned, or no longer listening: what came in on the old channel stops.
        for (RadioListener before : listening.values()) {
            RadioListener after = nowListening.get(before.place());
            if (after == null || after.channel() != before.channel()) {
                forget(before.place());
                ServerLevel level = server.getLevel(before.place().dimension());
                if (level != null && level.isLoaded(before.place().pos())) {
                    before.source().retuned(level, before.place().pos());
                }
            }
        }
        listening = nowListening;
        active = List.copyOf(nowListening.values());
        Map<Integer, RadioPlace> nowCallers = new HashMap<>();
        calls.values().forEach(list -> list.forEach(call -> nowCallers.put(call.senderId(), call.phone())));
        callers = Map.copyOf(nowCallers);
        TelephoneListeners.publish(callListeners, speakers);
        for (RadioDeviceSource source : SOURCES) {
            source.scanned(server, this);
        }
        cleanup(now);
    }

    /** The phones on a call {@code listener} hears, as {@link TelephoneListeners.Listener}s. */
    private void hearCalls(ServerLevel level, AirBackend air, RadioListener listener, List<CallTransmitter> calls,
                           List<TelephoneListeners.Listener> out, long now) {
        RadioPlace place = listener.place();
        Set<RadioPlace> before = callsHeard.getOrDefault(place, Set.of());
        List<RadioPlace> heardNow = new ArrayList<>();
        for (CallTransmitter call : calls) {
            Reception reception = Reception.of(listener, call.channel());
            if (reception == null || listener.deafTo().contains(call.phone().pos())) {
                continue;
            }
            AirBackend.Reach reached = air.reach(level, call.rfLevel(), call.tx(), listener.rx());
            if (reached == AirBackend.Reach.REACHED || reached == AirBackend.Reach.UNDECIDED && before.contains(call.phone())) {
                heardNow.add(call.phone());
                out.add(new TelephoneListeners.Listener(place.dimension(), call.phone().pos(), place.pos(), reception.gain(),
                        reception.quality()));
                noteHeard(place, call.phone(), reception.poor(), now);
                if (!reception.poor() && call.label() != null) {
                    lastName.put(place, new Named(call.label(), now));
                }
            }
        }
        callsHeard.put(place, Set.copyOf(heardNow));
    }

    // --- messages on the air ------------------------------------------------------

    private void heard(Transmission transmission) {
        List<AirContent> contents = AirMessages.decode(transmission.payload());
        if (contents.isEmpty()) {
            return;
        }
        ServerLevel level = transmission.level();
        long now = server.getTickCount();
        long id = transmission.id();
        // The first copy of a transmission is applied; a repeater's copy of it only reaches further.
        boolean fresh = id == 0 || applied.putIfAbsent(id, now) == null;
        StationDirectory.Update station = stations.apply(level.dimension(), transmission.senderId(), contents, fresh, now);
        AirContent.Audio audio = null;
        for (AirContent content : contents) {
            if (content instanceof AirContent.Audio found) {
                audio = found;
                break;
            }
        }
        boolean playsAudio = audio != null && CallAudio.available();
        AirBackend air = RadioAir.backend();
        if (air == null || active.isEmpty() || !playsAudio && station.playing() == null && station.name() == null) {
            return;
        }
        Object source = new Station(transmission.senderId());
        RadioPlace caller = callers.get(transmission.senderId());
        for (RadioListener listener : active) {
            RadioPlace place = listener.place();
            Reception reception = place.dimension() == level.dimension() ? Reception.of(listener, transmission.channel()) : null;
            if (reception == null || !listener.source().stillOn(level, place, listener.channel())
                    || !reaches(level, air, transmission, listener, now)
                    || id != 0 && seen.putIfAbsent(new Seen(place, id), now) != null) {
                continue;
            }
            if (!reception.poor() && station.name() != null) {
                lastName.put(place, new Named(station.name(), now));
            }
            // A call heard directly (or the listener's own call) isn't played again from its copies on the air.
            boolean hearsCallItself = caller != null && (listener.deafTo().contains(caller.pos())
                    || callsHeard.getOrDefault(place, Set.of()).contains(caller));
            if (station.playing() != null && listener.accepts(ContentKind.STATION_SOUNDS) && !hearsCallItself) {
                playback.sounds(level, place, transmission.senderId(), caller, station.playing(), station.once(), reception);
                noteHeard(place, source, reception.poor(), now);
            }
            if (playsAudio && listener.accepts(audio.kind()) && !hearsCallItself) {
                playback.audio(place, transmission.senderId(), caller, audio.dfpwm(), reception, now);
                noteHeard(place, source, reception.poor(), now);
            }
        }
    }

    /** Whether {@code transmission} reaches {@code listener}'s antennas; cached a second. */
    private boolean reaches(ServerLevel level, AirBackend air, Transmission transmission, RadioListener listener, long now) {
        ReachKey key = new ReachKey(listener.place(), transmission.origin().asLong());
        Cached cached = reach.get(key);
        if (cached != null && now - cached.tick() <= REACH_TTL_TICKS) {
            return cached.reached();
        }
        AirBackend.Reach reached = air.reach(level, transmission.rfLevel(), transmission.tx(), listener.rx());
        if (reached == AirBackend.Reach.UNDECIDED) {
            return cached != null && cached.reached();
        }
        reach.put(key, new Cached(now, reached == AirBackend.Reach.REACHED));
        return reached == AirBackend.Reach.REACHED;
    }

    // --- bookkeeping --------------------------------------------------------------

    /** The listener at {@code place} heard {@code source} (a phone's place, a station). */
    private void noteHeard(RadioPlace place, Object source, boolean poor, long now) {
        heard.put(place, now);
        if (!poor) {
            heardExact.put(place, now);
            sources.computeIfAbsent(place, k -> new HashMap<>()).put(source, now);
        }
    }

    /** Two or more things on the listener's own channel lately: they come out over each other, with hiss. */
    private boolean crowded(RadioPlace place, long now) {
        Map<Object, Long> lately = sources.get(place);
        if (lately == null) {
            return false;
        }
        int count = 0;
        for (long tick : lately.values()) {
            if (now - tick <= QUIET_TICKS && ++count >= 2) {
                return true;
            }
        }
        return false;
    }

    private static boolean recently(Map<RadioPlace, Long> ticks, RadioPlace place, long now) {
        Long at = ticks.get(place);
        return at != null && now - at <= QUIET_TICKS;
    }

    /** Drops everything known about what the listener at {@code place} heard. */
    private void forget(RadioPlace place) {
        heard.remove(place);
        heardExact.remove(place);
        sources.remove(place);
        lastName.remove(place);
        callsHeard.remove(place);
        reach.keySet().removeIf(key -> key.listener().equals(place));
        playback.forget(place);
    }

    private void cleanup(long now) {
        reach.values().removeIf(cached -> now - cached.tick() > REACH_TTL_TICKS * 4);
        lastName.values().removeIf(named -> now - named.tick() > NAME_HOLD_TICKS);
        applied.values().removeIf(tick -> now - tick > SEEN_TTL_TICKS);
        seen.values().removeIf(tick -> now - tick > SEEN_TTL_TICKS);
        sources.values().removeIf(lately -> {
            lately.values().removeIf(tick -> now - tick > QUIET_TICKS);
            return lately.isEmpty();
        });
        stations.cleanup(now);
        playback.cleanup(now);
    }
}
