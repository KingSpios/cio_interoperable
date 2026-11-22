package com.cio.createinteroperable.radio.station;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.RadioAir;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A {@link RadioStation} (a Radio Telephone, a Radio Telephone Interconnect) on the air, by the
 * network's own rules ({@link AirBackend}):
 * <ul>
 *   <li><b>Antennas</b> are found on its pins as a radio modem finds them: from the TX pin every
 *   transmitting antenna or dish, from the RX pin every receiving one, at most 8 each.</li>
 *   <li><b>On the air.</b> While it transmits, the station holds its channel(s) on the network
 *   ({@link AirBackend#onAir}), like a live modem: the network's tools list it, and modems and
 *   other stations see it as a carrier.</li>
 *   <li><b>Links.</b> Two stations hear each other when one's TX antennas reach the other's RX
 *   antennas with a margin left, both ways. A link needs {@link #CONNECT_MARGIN} to come up and
 *   is only lost after {@link #DROP_AFTER_MISSES} checks in a row below zero, so a call on the
 *   edge doesn't flicker. Both stations share one record per pair, so they always agree.</li>
 *   <li><b>Interference.</b> Any other transmitter on the channel whose signal reaches this
 *   station's RX antennas with a margin ({@link AirBackend#interference}): the channel is busy
 *   for a new call, and degrades or breaks a call in progress.</li>
 * </ul>
 * Without a network ({@link RadioAir#backend}), or once it changed shape, the station has no
 * radio ({@link #available}); wired calls on a phone's data pin still work.
 */
public final class RadioLinks {
    private static final int SCAN_EVERY_TICKS = 20;
    /** How long a link check stands. */
    private static final int LINK_TTL_TICKS = 20;
    /** Blocks of margin a link needs to come up; once up, it holds down to zero. */
    public static final double CONNECT_MARGIN = 4.0;
    /** Checks in a row below zero margin before an up link is lost (3 s). */
    private static final int DROP_AFTER_MISSES = 3;
    private static final int FORGET_LINK_TICKS = 200;
    /**
     * How often a station's hold on its channels is refreshed (the addon forgets a transmitter
     * 40 ticks after its last refresh; its modems refresh every 5). One entry per half: a phone
     * uses half 0, an interconnect one half per channel it carries a call on (0, 1, ...).
     */
    private static final int ON_AIR_REFRESH_TICKS = 5;

    /** One record per pair of stations, read by both. Server thread only. */
    private static final Map<PairKey, Link> LINKS = new HashMap<>();

    private record PairKey(ResourceKey<Level> dimension, long first, long second) {
    }

    /**
     * {@code there} = the first station's TX to the second's RX, {@code back} the other way
     * (-1 when out of reach). Versions are each station's antenna set when it was checked.
     */
    private record Link(long checked, boolean alive, double there, double back, int misses,
                        int firstVersion, int secondVersion) {
    }

    private final RadioStation station;
    private List<BlockPos> tx = List.of();
    private List<BlockPos> rx = List.of();
    /** Bumped whenever the antennas change, so links checked against the old set are redone. */
    private int version;
    private boolean scanned;
    /** Halves holding a channel on the air, and their channels. */
    private int[] onAir = new int[0];

    public RadioLinks(RadioStation station) {
        this.station = station;
    }

    public int txCount() {
        return tx.size();
    }

    public int rxCount() {
        return rx.size();
    }

    /** The receiving antennas on the RX pin, as last scanned. */
    public List<BlockPos> rxAntennas() {
        return rx;
    }

    /** Whether there is a network to be on. */
    public boolean available() {
        AirBackend air = RadioAir.backend();
        return air != null && air.available();
    }

    /** As {@link #tick(ServerLevel, int[])}, for a phone: on its one channel while {@code transmitting}. */
    public void tick(ServerLevel level, boolean transmitting, int channel) {
        tick(level, transmitting ? new int[]{channel} : new int[0]);
    }

    /**
     * Rescans the antenna pins now and then; while transmitting on any of {@code channels},
     * lights the TX antennas and holds the channels on the air, one half per channel.
     */
    public void tick(ServerLevel level, int[] channels) {
        AirBackend air = RadioAir.backend();
        if (air == null || !air.available()) {
            onAir = new int[0];
            return;
        }
        long now = level.getGameTime();
        if (!scanned || (now + station.getBlockPos().asLong()) % SCAN_EVERY_TICKS == 0) {
            scan(level, air);
        }
        int[] next = tx.isEmpty() ? new int[0] : channels;
        if (next.length > 0) {
            air.driveAntennas(level, tx);
        }
        for (int half = next.length; half < onAir.length; half++) {
            air.offAir(level, station.getBlockPos(), half);
        }
        if (next.length > 0 && (!Arrays.equals(next, onAir) || now % ON_AIR_REFRESH_TICKS == 0)) {
            double range = air.range(level, station.txLevel(), tx);
            for (int half = 0; half < next.length; half++) {
                air.onAir(level, station.getBlockPos(), half, next[half], range, tx);
            }
        }
        onAir = next.clone();
    }

    /** Off the air now (call over, station removed), rather than when the network forgets it. */
    public void leaveAir(ServerLevel level) {
        int[] halves = onAir;
        onAir = new int[0];
        AirBackend air = RadioAir.backend();
        if (air != null) {
            for (int half = 0; half < halves.length; half++) {
                air.offAir(level, station.getBlockPos(), half);
            }
        }
    }

    private void scan(ServerLevel level, AirBackend air) {
        scanned = true;
        List<BlockPos> rxAt = List.copyOf(air.pinAntennas(level, station.getBlockPos(), station.rxNode(), false));
        List<BlockPos> txAt = List.copyOf(air.pinAntennas(level, station.getBlockPos(), station.txNode(), true));
        if (!txAt.equals(tx) || !rxAt.equals(rx)) {
            version++;
        }
        tx = txAt;
        rx = rxAt;
    }

    /** The farthest any TX antenna reaches at {@code rfLevel}, before path loss; 0 without one. */
    public double reach(ServerLevel level, int rfLevel) {
        AirBackend air = RadioAir.backend();
        return air == null ? 0 : air.range(level, rfLevel, tx);
    }

    /** RF watts the TX antennas draw while transmitting at {@code rfLevel}. */
    public double rfWatts(ServerLevel level, int rfLevel) {
        AirBackend air = RadioAir.backend();
        return air == null ? 0 : air.rfWatts(level, rfLevel, tx);
    }

    /** The TX antennas as the air measures them. */
    public Antennas tx(ServerLevel level) {
        AirBackend air = RadioAir.backend();
        return air == null ? Antennas.NONE : air.antennas(level, tx);
    }

    /** The RX antennas as the air measures them. */
    public Antennas rx(ServerLevel level) {
        AirBackend air = RadioAir.backend();
        return air == null ? Antennas.NONE : air.antennas(level, rx);
    }

    // --- links between two stations -----------------------------------------------

    /** Whether this station and {@code other} hear each other, both ways. The caller checks power, channels and levels. */
    public boolean reaches(ServerLevel level, RadioLinks other) {
        Link link = link(level, other);
        return link != null && link.alive();
    }

    /** Blocks of margin {@code other}'s signal arrives here with (-1 when it doesn't); NaN when unknown yet. */
    public double marginFrom(ServerLevel level, RadioLinks other) {
        Link link = link(level, other);
        if (link == null) {
            return Double.NaN;
        }
        return isFirst(other) ? link.back() : link.there();
    }

    private boolean isFirst(RadioLinks other) {
        return station.getBlockPos().asLong() < other.station.getBlockPos().asLong();
    }

    @Nullable
    private Link link(ServerLevel level, RadioLinks other) {
        AirBackend air = RadioAir.backend();
        if (air == null || !air.available() || other == this) {
            return null;
        }
        RadioLinks first = isFirst(other) ? this : other;
        RadioLinks second = first == this ? other : this;
        PairKey key = new PairKey(level.dimension(), first.station.getBlockPos().asLong(), second.station.getBlockPos().asLong());
        long now = level.getGameTime();
        Link cached = LINKS.get(key);
        boolean current = cached != null && cached.firstVersion() == first.version && cached.secondVersion() == second.version;
        if (current && now - cached.checked() < LINK_TTL_TICKS && now >= cached.checked()) {
            return cached;
        }
        Double there = margin(level, air, first, second);
        Double back = there == null ? null : margin(level, air, second, first);
        if (there == null || back == null) {
            return cached; // the network ran out of time this tick: the last answer stands
        }
        double weakest = Math.min(there, back);
        boolean alive;
        int misses = 0;
        if (current && cached.alive()) {
            misses = weakest >= 0 ? 0 : cached.misses() + 1;
            alive = misses < DROP_AFTER_MISSES;
        } else {
            alive = weakest >= CONNECT_MARGIN;
        }
        Link link = new Link(now, alive, there, back, misses, first.version, second.version);
        LINKS.put(key, link);
        if (LINKS.size() > 256) {
            LINKS.values().removeIf(old -> now - old.checked() > FORGET_LINK_TICKS || now < old.checked());
        }
        return link;
    }

    /** Margin from {@code from}'s TX antennas to {@code to}'s RX antennas, -1 out of reach, null when undecided. */
    @Nullable
    private static Double margin(ServerLevel level, AirBackend air, RadioLinks from, RadioLinks to) {
        if (from.tx.isEmpty() || to.rx.isEmpty()) {
            return -1.0;
        }
        AirBackend.Signal signal = air.signal(level, from.station.txLevel(), air.antennas(level, from.tx), air.antennas(level, to.rx));
        return switch (signal.reach()) {
            case UNDECIDED -> null;
            case REACHED -> signal.margin();
            case OUT_OF_REACH -> -1.0;
        };
    }

    // --- interference -------------------------------------------------------------

    /**
     * The strongest margin by which any other transmitter on {@code channel} reaches this
     * station's RX antennas; 0 when none does. {@code exclude} are the positions of the call's
     * own stations.
     */
    public double interference(ServerLevel level, int channel, Set<BlockPos> exclude) {
        AirBackend air = RadioAir.backend();
        if (air == null || rx.isEmpty()) {
            return 0;
        }
        return air.interference(level, channel, air.antennas(level, rx), exclude);
    }
}
