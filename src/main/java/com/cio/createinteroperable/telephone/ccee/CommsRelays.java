package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.telephone.TelephoneBridges;
import com.cio.createinteroperable.telephone.TelephoneNode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Every loaded Radio Telephone Interconnect, and the bridge {@code ComputerModule} installs in
 * {@link TelephoneBridges}:
 * <ul>
 *   <li>a radio phone and a wired phone reach each other when an interconnect hears the radio
 *   phone on its band and its tap wire reaches the wired phone ({@link CommsRelayBlockEntity#canCarry});</li>
 *   <li>two wired phones reach each other over a trunk: one interconnect's tap reaches the
 *   first, another's the second, and the two interconnects hear each other on a shared part
 *   of their bands, neither locked to a different ID ({@link CommsRelayBlockEntity#canTrunk}).</li>
 * </ul>
 */
public final class CommsRelays {
    /** Server and (in singleplayer) client copies alike: callers filter by level. */
    // Copy-on-write: the client thread adds/removes copies while the server thread iterates
    // (same ConcurrentModificationException that crashed TelephoneRegistry in 0.1.403).
    private static final java.util.concurrent.CopyOnWriteArrayList<CommsRelayBlockEntity> LOADED =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The two interconnects joining a trunk call: {@code near} serves the caller's side, {@code far} the other. */
    record Trunk(CommsRelayBlockEntity near, CommsRelayBlockEntity far) {
    }

    /** What {@code ComputerModule} registers: reach for both kinds of call, and the trunk's channel claim. */
    public static final TelephoneBridges.Bridge BRIDGE = new TelephoneBridges.Bridge() {
        @Override
        public boolean reaches(TelephoneNode from, TelephoneNode to) {
            return bridges(from, to);
        }

        @Override
        public boolean channelBusy(TelephoneNode from, TelephoneNode to) {
            return trunkBusy(from, to);
        }
    };

    private CommsRelays() {
    }

    static void add(CommsRelayBlockEntity relay) {
        LOADED.addIfAbsent(relay);
    }

    static void remove(CommsRelayBlockEntity relay) {
        LOADED.remove(relay);
    }

    /** Every loaded interconnect (server and client copies: callers filter by level). */
    static List<CommsRelayBlockEntity> loaded() {
        return List.copyOf(LOADED);
    }

    /**
     * The bridge: a radio phone on the air and a phone that isn't through one interconnect, or
     * two phones off the air (wired phones, and Radio Telephones on the RTI route) over a trunk.
     */
    public static boolean bridges(TelephoneNode from, TelephoneNode to) {
        boolean fromAir = onAir(from), toAir = onAir(to);
        if (fromAir && !toAir) {
            return carrier((RadioTelephoneBlockEntity) from, to) != null;
        }
        if (toAir && !fromAir) {
            return carrier((RadioTelephoneBlockEntity) to, from) != null;
        }
        return !fromAir && trunk(from, to) != null;
    }

    /**
     * The name of the network {@code phone} is on, for its visor ({@code TelephoneNetworks}): the
     * label of the interconnect serving its wire (a Radio Telephone on the RTI route: the one it
     * chose; any other phone: the nearest its wire reaches), "RTI nnnn" for an unlabelled one,
     * null with none.
     */
    @Nullable
    public static String networkName(TelephoneNode phone) {
        if (!(phone instanceof BlockEntity be) || !(be.getLevel() instanceof ServerLevel level)) {
            return null;
        }
        CommsRelayBlockEntity relay = null;
        if (phone instanceof RadioTelephoneBlockEntity radio && radio.rtiPos() != null
                && level.getBlockEntity(radio.rtiPos()) instanceof CommsRelayBlockEntity chosen) {
            relay = chosen;
        } else if (!onAir(phone)) {
            relay = nearestOnWire(level, phone, CommsRelayBlockEntity.NO_ID);
        }
        if (relay == null) {
            return null;
        }
        if (!relay.label().isEmpty()) {
            return relay.label();
        }
        return relay.stationId() != CommsRelayBlockEntity.NO_ID ? "RTI " + CommsRelayBlockEntity.formatId(relay.stationId()) : null;
    }

    /** A Radio Telephone on its own antennas (the DIRECT route); every other phone is a wired one here. */
    public static boolean onAir(@Nullable TelephoneNode node) {
        return node instanceof RadioTelephoneBlockEntity radio && radio.onAir();
    }

    /**
     * The interconnect nearest {@code phone} that its tap wire reaches (in its area), or null;
     * with {@code lock} set, only one bearing that station ID.
     */
    @Nullable
    static CommsRelayBlockEntity nearestOnWire(ServerLevel level, TelephoneNode phone, int lock) {
        CommsRelayBlockEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (CommsRelayBlockEntity relay : LOADED) {
            if (relay.getLevel() != level || relay.isRemoved() || (lock != CommsRelayBlockEntity.NO_ID && relay.stationId() != lock)
                    || !relay.reachesOnWire(level, phone)) {
                continue;
            }
            double distance = relay.getBlockPos().distSqr(phone.telephonePos());
            if (distance < bestDistance) {
                best = relay;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * The interconnect that joins {@code radio} to {@code wired}, or null. The one already
     * carrying this phone's call wins, so a call never hops between interconnects; otherwise
     * the lowest position, so both phones always pick the same one.
     */
    @Nullable
    static CommsRelayBlockEntity carrier(RadioTelephoneBlockEntity radio, TelephoneNode wired) {
        if (!(radio.getLevel() instanceof ServerLevel level)) {
            return null;
        }
        CommsRelayBlockEntity best = null;
        for (CommsRelayBlockEntity relay : LOADED) {
            if (relay.getLevel() != level || relay.isRemoved() || !relay.canCarry(level, radio, wired)) {
                continue;
            }
            if (relay.carries(radio)) {
                return relay;
            }
            if (best == null || relay.getBlockPos().asLong() < best.getBlockPos().asLong()) {
                best = relay;
            }
        }
        return best;
    }

    /** Whether any interconnect has this phone's call on one of its channels. */
    static boolean carried(RadioTelephoneBlockEntity radio) {
        for (CommsRelayBlockEntity relay : LOADED) {
            if (relay.getLevel() == radio.getLevel() && relay.carries(radio)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The two interconnects that join wired phones {@code from} and {@code to} over a trunk, or
     * null. A pair already carrying this call wins; otherwise the lowest positions, so both
     * phones always pick the same pair. Never two phones the wire already joins.
     */
    @Nullable
    static Trunk trunk(TelephoneNode from, TelephoneNode to) {
        if (!(from instanceof BlockEntity be) || !(be.getLevel() instanceof ServerLevel level) || from == to
                || from.canReachByWire(to)) {
            return null;
        }
        List<CommsRelayBlockEntity> near = new ArrayList<>(), far = new ArrayList<>();
        for (CommsRelayBlockEntity relay : LOADED) {
            if (relay.getLevel() != level || relay.isRemoved() || !relay.isOn()) {
                continue;
            }
            if (relay.serves(level, from)) {
                near.add(relay);
            }
            if (relay.serves(level, to)) {
                far.add(relay);
            }
        }
        Trunk best = null;
        for (CommsRelayBlockEntity a : near) {
            for (CommsRelayBlockEntity b : far) {
                if (!a.canTrunk(level, b)) {
                    continue;
                }
                if (a.trunks(from, b)) {
                    return new Trunk(a, b);
                }
                if (best == null || a.getBlockPos().asLong() < best.near().getBlockPos().asLong()
                        || (a == best.near() && b.getBlockPos().asLong() < best.far().getBlockPos().asLong())) {
                    best = new Trunk(a, b);
                }
            }
        }
        return best;
    }

    /** Whether any interconnect has this wired phone's call on a trunk channel. */
    static boolean trunkCarried(TelephoneNode wired) {
        for (CommsRelayBlockEntity relay : LOADED) {
            if (relay.carriesTrunk(wired)) {
                return true;
            }
        }
        return false;
    }

    /** Claims a trunk channel for {@code from}'s call to {@code to}; true when the trunk has none free. */
    private static boolean trunkBusy(TelephoneNode from, TelephoneNode to) {
        if (onAir(from) || onAir(to)) {
            return false; // the radio phone's own check claims its interconnect channel
        }
        Trunk trunk = trunk(from, to);
        return trunk != null && !trunk.near().claimTrunk(trunk.far(), from, to);
    }

    /** Loaded interconnects on {@code level} with station ID {@code id}, other than {@code except}. */
    static List<CommsRelayBlockEntity> withId(ServerLevel level, int id, CommsRelayBlockEntity except) {
        List<CommsRelayBlockEntity> out = new ArrayList<>();
        for (CommsRelayBlockEntity relay : LOADED) {
            if (relay != except && relay.getLevel() == level && !relay.isRemoved() && relay.stationId() == id) {
                out.add(relay);
            }
        }
        return out;
    }

    /** Loaded interconnects on {@code level} it could trunk with now, other than {@code relay}. */
    static boolean anyTrunkPartner(ServerLevel level, CommsRelayBlockEntity relay) {
        for (CommsRelayBlockEntity other : LOADED) {
            if (other != relay && other.getLevel() == level && !other.isRemoved() && relay.canTrunk(level, other)) {
                return true;
            }
        }
        return false;
    }
}
