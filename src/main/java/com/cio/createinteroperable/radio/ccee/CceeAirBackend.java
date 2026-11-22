package com.cio.createinteroperable.radio.ccee;

import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.Antennas;
import com.cio.createinteroperable.radio.station.RadioLinks;
import com.cio.createinteroperable.radio.station.RadioStation;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.goggles.ccee.RadioEmissions;
import com.newclear.ccceaddon.block.entity.CEERadioAntennaBlockEntity;
import com.newclear.ccceaddon.block.entity.CEERadioStation;
import com.newclear.ccceaddon.util.CEERadioLink;
import com.newclear.ccceaddon.util.CEERadioNet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The ComputerCraft CEE Addon's air as CIO's {@link AirBackend}, by its own rules (read from its
 * 1.0.0+314b2cb jar): its propagation ({@code CEERadioLink}: reach per level, dish beams, height
 * bonus, path loss through every block), its antennas ({@link CceeAntennas}), its transmitter
 * registry ({@code CEERadioNet}), its modems' own delivery for what CIO stations send
 * ({@link CceeAir#broadcast}), its modems' messages handed in by {@link CceeAir#modemSent}.
 * Addon internals, fenced: if a later addon changes shape this logs once, reports itself
 * unavailable and answers "nothing" from then on.
 */
public final class CceeAirBackend implements AirBackend {
    public static final CceeAirBackend INSTANCE = new CceeAirBackend();

    private volatile boolean broken;

    private CceeAirBackend() {
    }

    @Override
    public boolean available() {
        return !broken;
    }

    // --- the world on the air -----------------------------------------------------

    @Override
    public Antennas omni(ServerLevel level, BlockPos pos) {
        return fenced(Antennas.NONE, () -> Antennas.omni(CEERadioLink.worldPos(level, pos)));
    }

    @Override
    public Antennas antennas(ServerLevel level, List<BlockPos> antennas) {
        return antennas.isEmpty() ? Antennas.NONE : fenced(Antennas.NONE, () -> CceeAntennas.of(level, antennas));
    }

    @Override
    public List<BlockPos> pinAntennas(ServerLevel level, BlockPos pos, int node, boolean transmit) {
        return fenced(List.of(), () -> {
            List<BlockPos> out = new ArrayList<>();
            for (CEERadioAntennaBlockEntity antenna : CceeAntennas.cabled(level, pos, node)) {
                // A dish sends whichever pin it is cabled to; it receives on the RX pin too.
                boolean sends = antenna.isTransmitter() || antenna.isDirectional();
                if (transmit ? sends : !antenna.isTransmitter()) {
                    out.add(antenna.getBlockPos().immutable());
                }
            }
            return out;
        });
    }

    @Override
    public List<BlockPos> wiredRxAntennas(ServerLevel level, BlockPos pos, int node) {
        return fenced(List.of(), () -> CceeAntennas.wiredRx(level, pos, node));
    }

    @Override
    public List<BlockPos> wiredSpeakers(ServerLevel level, BlockPos pos, int node) {
        return fenced(List.of(), () -> CceeAntennas.wiredSpeakers(level, pos, node));
    }

    // --- signals ------------------------------------------------------------------

    @Override
    public Signal signal(ServerLevel level, int rfLevel, Antennas tx, Antennas rx) {
        if (tx.isEmpty() || rx.isEmpty()) {
            return Signal.NONE;
        }
        return fenced(Signal.NONE, () -> {
            CEERadioLink.Hop hop = CEERadioLink.bestHop(level, rfLevel, tx.positions(), tx.axes(), rx.positions(), rx.axes());
            if (hop == CEERadioLink.BUSY) {
                return Signal.UNDECIDED;
            }
            if (hop == null) {
                return Signal.NONE;
            }
            return new Signal(hop.margin() >= 0 ? Reach.REACHED : Reach.OUT_OF_REACH, hop.margin(), hop.distance());
        });
    }

    @Override
    public double range(ServerLevel level, int rfLevel, List<BlockPos> tx) {
        return fenced(0.0, () -> {
            double range = 0;
            for (BlockPos at : tx) {
                range = Math.max(range, CEERadioLink.rangeFor(level, rfLevel, CEERadioLink.worldPos(level, at),
                        CceeAntennas.dishSize(level, at)));
            }
            return range;
        });
    }

    @Override
    public double rfWatts(ServerLevel level, int rfLevel, List<BlockPos> tx) {
        return fenced(0.0, () -> {
            double watts = 0;
            for (BlockPos at : tx) {
                watts += CEERadioLink.wattsFor(rfLevel, CceeAntennas.dishSize(level, at));
            }
            return watts;
        });
    }

    /** Every transmitter the addon's registry has covering {@code rx} on {@code channel}: CIO stations on the air, and modems while they send. */
    @Override
    public double interference(ServerLevel level, int channel, Antennas rx, Set<BlockPos> exclude) {
        if (rx.isEmpty()) {
            return 0;
        }
        return fenced(0.0, () -> {
            Set<CEERadioNet.Key> seen = new HashSet<>();
            double strongest = 0;
            for (Vec3 at : rx.positions()) {
                for (CEERadioNet.Covering covering : CEERadioNet.covering(level, at, channel)) {
                    CEERadioNet.Key key = covering.key();
                    if (exclude.contains(key.pos()) || !seen.add(key)) {
                        continue;
                    }
                    strongest = Math.max(strongest, marginOf(level, key, channel, rx));
                }
            }
            return strongest;
        });
    }

    /** How strongly the transmitter at {@code key} reaches {@code rx}; 0 when it doesn't, or can't be told. */
    private double marginOf(ServerLevel level, CEERadioNet.Key key, int channel, Antennas rx) {
        BlockPos pos = key.pos();
        if (!level.isLoaded(pos)) {
            return 0;
        }
        Antennas tx;
        int rfLevel;
        if (level.getBlockEntity(pos) instanceof RadioStation other) {
            RadioLinks radio = other.radioLinks();
            if (radio.txCount() == 0 || !other.transmitsOn(channel)) {
                return 0;
            }
            tx = radio.tx(level);
            rfLevel = other.txLevel();
        } else {
            // A modem only holds the channel while it is actually sending.
            if (!CceeAir.transmittedRecently(level, key)) {
                return 0;
            }
            CEERadioStation station = CEERadioNet.resolve(level, key);
            if (station == null || !station.canTransmitRf() || station.getChannel() != channel) {
                return 0;
            }
            tx = new Antennas(station.txWorld(level), station.txAxes(level));
            rfLevel = station.getRfLevel();
        }
        Signal signal = signal(level, rfLevel, tx, rx);
        return signal.reach() == Reach.REACHED ? Math.max(0, signal.margin()) : 0;
    }

    // --- a CIO station on the air -------------------------------------------------

    @Override
    public void onAir(ServerLevel level, BlockPos station, int half, int channel, double range, List<BlockPos> tx) {
        fenced(null, () -> {
            CEERadioNet.transmitting(level, station, half, channel, range, CceeAntennas.world(level, tx));
            return null;
        });
    }

    @Override
    public void offAir(ServerLevel level, BlockPos station, int half) {
        fenced(null, () -> {
            CEERadioNet.notTransmitting(level, station, half);
            return null;
        });
    }

    @Override
    public void driveAntennas(ServerLevel level, List<BlockPos> tx) {
        fenced(null, () -> {
            for (BlockPos at : tx) {
                if (level.isLoaded(at) && level.getBlockEntity(at) instanceof CEERadioAntennaBlockEntity antenna) {
                    antenna.drive();
                }
            }
            return null;
        });
    }

    @Override
    public int transmit(ServerLevel level, BlockPos from, int senderId, int channel, int rfLevel, Antennas tx, double range,
                        Map<String, Object> payload, boolean audio) {
        return broken ? 0 : CceeAir.broadcast(level, from, senderId, channel, rfLevel, tx, range, payload, audio);
    }

    @Override
    public void antennasReceiving(ServerLevel level, List<BlockPos> antennas) {
        RadioEmissions.received(level, antennas);
    }

    // --- fencing ------------------------------------------------------------------

    private <T> T fenced(T fallback, Supplier<T> call) {
        if (broken) {
            return fallback;
        }
        try {
            return call.get();
        } catch (LinkageError | RuntimeException e) {
            broken = true;
            CreateInteroperable.LOGGER.warn("ComputerCraft CEE Addon changed shape: CIO's radios can no longer use its air "
                    + "(wired calls on a phone's data pin still work)", e);
            return fallback;
        }
    }
}
