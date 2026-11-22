package com.cio.createinteroperable.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The radio network CIO's radios live on, as an adapter: how the world maps onto the air, which
 * antennas a block is wired to, whether a signal gets from one set of antennas to another, who
 * else holds a channel, and how a CIO station's message gets onto the network for the network's
 * own receivers. Everything else (who listens, what is on the air, how it sounds, phone links)
 * is CIO's own and doesn't care which network this is.
 *
 * <p>Today the one implementation is the ComputerCraft CEE Addon's air
 * ({@code radio.ccee.CceeAirBackend}): its own propagation and antenna rules, its transmitter
 * registry, its modems' delivery (so its computers, its own speakers and its repeaters take what
 * CIO stations send), with its modems' messages handed in through {@link RadioAir#heard}. When
 * the addon carries more itself, the adapter is where that is taken up: a listener the addon
 * already plays something on stops accepting it ({@link RadioListener#accepts}), and nothing
 * else changes.</p>
 *
 * <p>Implementations fence the network's internals: a call that fails because the network
 * changed shape answers "nothing" (empty, {@link Reach#OUT_OF_REACH}, 0), {@link #available}
 * turns false, and it logs once.</p>
 */
public interface AirBackend {

    /** False once the network turned out not to have the shape this was built against. */
    boolean available();

    // --- the world on the air -----------------------------------------------------

    /** The block at {@code pos} as one omni antenna (a radio receiver is its own). */
    Antennas omni(ServerLevel level, BlockPos pos);

    /** The antennas at {@code antennas} (positions of antenna blocks), with their beams. */
    Antennas antennas(ServerLevel level, List<BlockPos> antennas);

    /**
     * The antennas on node {@code node} of the block at {@code pos}, as a radio modem's pin finds
     * them (the network's own cable, at most 8), by position: {@code transmit} = the ones that
     * send (antennas and dishes), else the ones that receive.
     */
    List<BlockPos> pinAntennas(ServerLevel level, BlockPos pos, int node, boolean transmit);

    /**
     * The receiving antennas (and dishes) wired to node {@code node} of the block at {@code pos}
     * along any wire, by position (a radio receiver's antenna pin).
     */
    List<BlockPos> wiredRxAntennas(ServerLevel level, BlockPos pos, int node);

    /**
     * The speakers wired to node {@code node} of the block at {@code pos} along any wire that can
     * sound now, by position (a radio receiver's speaker pin): the network's own speakers that
     * have power, and every {@link RadioSpeaker} that is live.
     */
    List<BlockPos> wiredSpeakers(ServerLevel level, BlockPos pos, int node);

    // --- signals ------------------------------------------------------------------

    /** How a signal sent at {@code rfLevel} from {@code tx} arrives at {@code rx}. */
    Signal signal(ServerLevel level, int rfLevel, Antennas tx, Antennas rx);

    /** Whether a signal sent at {@code rfLevel} from {@code tx} arrives at {@code rx}. */
    default Reach reach(ServerLevel level, int rfLevel, Antennas tx, Antennas rx) {
        return signal(level, rfLevel, tx, rx).reach();
    }

    /** The farthest the transmitting antennas at {@code tx} reach at {@code rfLevel}, before path loss; 0 without any. */
    double range(ServerLevel level, int rfLevel, List<BlockPos> tx);

    /** The power the transmitting antennas at {@code tx} draw while sending at {@code rfLevel}, in watts. */
    double rfWatts(ServerLevel level, int rfLevel, List<BlockPos> tx);

    /**
     * The strongest margin by which any transmitter on {@code channel} other than those at
     * {@code exclude} (stations on the air, the network's own transmitters while they send)
     * reaches {@code rx}; 0 when none does.
     */
    double interference(ServerLevel level, int channel, Antennas rx, Set<BlockPos> exclude);

    // --- a CIO station on the air -------------------------------------------------

    /**
     * The station at {@code station} holds {@code channel} (one entry per {@code half}: a station
     * carrying several calls has one per channel) with its transmitting antennas {@code tx} and
     * {@code range}: the network's own tools and transmitters see it as a carrier. Refreshed
     * while it lasts; {@link #offAir} ends it.
     */
    void onAir(ServerLevel level, BlockPos station, int half, int channel, double range, List<BlockPos> tx);

    void offAir(ServerLevel level, BlockPos station, int half);

    /** The transmitting antennas at {@code tx} are sending now (lights them). */
    void driveAntennas(ServerLevel level, List<BlockPos> tx);

    /**
     * A CIO station at {@code from} (sender id {@code senderId}) sends {@code payload} on
     * {@code channel} from {@code tx} at {@code rfLevel}: the network's own receivers it reaches
     * take it as they take each other's ({@code audio}: the payload is the network's own audio
     * format, played by its own speakers). Returns how many took it.
     */
    int transmit(ServerLevel level, BlockPos from, int senderId, int channel, int rfLevel, Antennas tx, double range,
                 Map<String, Object> payload, boolean audio);

    /** {@code antennas} are catching a signal now (for Radio Goggles). */
    default void antennasReceiving(ServerLevel level, List<BlockPos> antennas) {
    }

    /** The answer to {@link #reach}. */
    enum Reach {
        REACHED,
        OUT_OF_REACH,
        /** Not decided this tick (the network ran out of time): the last answer stands. */
        UNDECIDED
    }

    /**
     * How a signal arrives: {@code margin} = blocks of reach left over (below 0: it doesn't
     * arrive), {@code distance} = how far it came; both NaN unless {@link Reach#REACHED} or
     * {@link Reach#OUT_OF_REACH} with a measured margin.
     */
    record Signal(Reach reach, double margin, double distance) {
        public static final Signal NONE = new Signal(Reach.OUT_OF_REACH, -1, Double.NaN);
        public static final Signal UNDECIDED = new Signal(Reach.UNDECIDED, Double.NaN, Double.NaN);
    }
}
