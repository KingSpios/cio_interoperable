package com.cio.createinteroperable.radio.ccee;

import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.Transmission;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.mixin.ccee.CEERadioStationAccessor;
import com.newclear.ccceaddon.block.entity.CEERadioStation;
import com.newclear.ccceaddon.util.CEENetwork;
import com.newclear.ccceaddon.util.CEERadioLink;
import com.newclear.ccceaddon.util.CEERadioNet;
import dan200.computercraft.shared.computer.core.ServerComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Where the ComputerCraft CEE Addon's modems and CIO's radios meet, both ways:
 * <ul>
 *     <li><b>In:</b> every message a Radio Modem half sends (its private {@code radiateOnce},
 *     relays included; {@code CEERadioStationAirMixin}) becomes a {@link Transmission} on
 *     {@link RadioAir}, for every CIO device that listens;</li>
 *     <li><b>Out:</b> a CIO station's message reaches every listening modem on its channel its
 *     TX antennas reach as another modem's would ({@link #broadcast}): computers, the modem's own
 *     speakers for typed audio, repeaters;</li>
 *     <li><b>Carrier:</b> when each modem half last went on the air ({@link #transmittedRecently}):
 *     a modem only occupies its channel while it is actually sending.</li>
 * </ul>
 * Addon internals, fenced: if a later addon changes them this logs once
 * and CIO's radios and its computers stop hearing each other.
 */
public final class CceeAir {
    /** Why a modem's transmit stopped before anything went on the air (its refusals, 1.0.0+314b2cb). */
    private static final Set<String> REFUSED = Set.of("unavailable", "unpowered", "switched_off",
            "tx_antenna_unpowered", "rx_modem", "silent", "not_sender", "rate_limited");
    /** A modem half counts as on its channel this long after it last sent (TeleLink keepalives come every 40). */
    private static final int ON_AIR_TICKS = 40;

    private record OnAir(ResourceKey<Level> dimension, long pos, int half) {
    }

    private static final Map<OnAir, Long> LAST_SENT = new HashMap<>();
    /** Ids for what CIO stations send. */
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private static boolean broken;

    private CceeAir() {
    }

    /**
     * A modem half just transmitted {@code payload} (from the mixin, on the server thread):
     * on the air for CIO's radios. Returns how many CIO devices took it as addressed to them.
     */
    public static int modemSent(CEERadioStation station, int senderId, Object payload, @Nullable String key, long id, int sent) {
        if (broken) {
            return 0;
        }
        try {
            if (sent <= 0 && REFUSED.contains(station.getLastError())) {
                return 0;
            }
            if (!(station.level() instanceof ServerLevel level)) {
                return 0;
            }
            long now = level.getGameTime();
            LAST_SENT.put(new OnAir(level.dimension(), station.getBlockPos().asLong(), station.half()), now);
            if (LAST_SENT.size() > 512) {
                LAST_SENT.values().removeIf(tick -> now - tick > ON_AIR_TICKS || now < tick);
            }
            if (key != null || !(payload instanceof Map<?, ?> message)) {
                return 0; // a published state, not a message
            }
            Antennas tx = new Antennas(station.txWorld(level), station.txAxes(level));
            if (tx.isEmpty()) {
                return 0;
            }
            return RadioAir.heard(new Transmission(level, station.getBlockPos(), station.getChannel(), tx,
                    station.getRfLevel(), senderId, id, message));
        } catch (LinkageError | RuntimeException e) {
            fail(e);
            return 0;
        }
    }

    /** Whether the modem half at {@code key} sent anything in the last {@link #ON_AIR_TICKS} ticks. */
    public static boolean transmittedRecently(ServerLevel level, CEERadioNet.Key key) {
        Long tick = LAST_SENT.get(new OnAir(level.dimension(), key.pos().asLong(), key.half()));
        long now = level.getGameTime();
        return tick != null && now - tick <= ON_AIR_TICKS && now >= tick;
    }

    /**
     * A CIO station at {@code from} (sender id {@code senderId}) transmits {@code payload} on
     * {@code channel} from {@code tx} ({@code range} = their farthest reach before path loss):
     * every modem half listening on that channel that it reaches takes it the way it takes another
     * modem's transmission. Typed audio ({@code audio}), and anything reaching a repeater, goes
     * through the modem's own delivery: its computers, its own speakers (the addon plays the audio
     * itself), its repeater queue (so it travels on, and CIO's radios hear the relay through
     * {@link #modemSent}). Other messages to an ordinary modem go to its computers directly, so no
     * modem's own send budget is spent on them, and the modem notes the transmission as heard, so a
     * repeater's relay of it isn't taken twice. Returns how many took it.
     */
    static int broadcast(ServerLevel level, BlockPos from, int senderId, int channel, int rfLevel, Antennas tx,
                         double range, Map<String, Object> payload, boolean audio) {
        if (broken || tx.isEmpty()) {
            return 0;
        }
        try {
            long now = level.getGameTime();
            long id = Long.MIN_VALUE + NEXT_ID.incrementAndGet(); // never one of the addon's own (counted up from 1)
            boolean bulk = CEENetwork.isBulk(payload);
            int took = 0;
            for (CEERadioNet.Key key : CEERadioNet.hits(level, from, -1, channel, tx.positions(), range)) {
                CEERadioStation station = CEERadioNet.resolve(level, key);
                if (station == null || station.getChannel() != channel || !station.canReceiveRf()) {
                    continue;
                }
                CEERadioLink.Hop hop = CEERadioLink.bestHop(level, rfLevel, tx.positions(), tx.axes(),
                        station.rxWorld(level), station.rxAxes(level));
                if (hop == null || hop == CEERadioLink.BUSY || hop.margin() < 0) {
                    continue;
                }
                CEERadioStationAccessor modem = (CEERadioStationAccessor) (Object) station;
                if (audio || station.isRepeater()) {
                    int kind = audio || bulk ? 1 : 0; // as the addon's own radiate sorts a message
                    took += modem.cio$deliver(now, station, null, senderId, hop, payload, null, kind, id, 0, audio);
                    continue;
                }
                Object[] air = {channel, hop.distance(), hop.margin()};
                int got = 0;
                for (ServerComputer computer : modem.cio$listeners(level)) {
                    if (CEENetwork.offerRadio(now, computer, air, senderId, payload, bulk)) {
                        got++;
                    }
                }
                if (got > 0) {
                    modem.cio$heardIds().put(id, now);
                }
                took += got;
            }
            return took;
        } catch (LinkageError | RuntimeException e) {
            fail(e);
            return 0;
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        LAST_SENT.clear();
    }

    private static void fail(Throwable e) {
        if (!broken) {
            broken = true;
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: CIO's radios and its computers "
                    + "no longer hear each other (phone-to-phone radio calls still work)", e);
        }
    }
}
