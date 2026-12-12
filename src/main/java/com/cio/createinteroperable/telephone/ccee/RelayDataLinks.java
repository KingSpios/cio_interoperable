package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Data links between two Radio Telephone Exchanges: a computer cabled to one exchange
 * opens a link to the exchange(s) with a station ID, and the two then carry text both ways
 * on one channel of their shared band, claimed exactly as a trunk call claims one (the
 * highest channel neither uses that no other transmitter reaches at either end). While
 * the link is open the channel is on the air: it counts against the band, draws RF power
 * and blocks other calls, as a call would.
 *
 * <p>Rate: {@link #BYTES_PER_TICK} characters a tick each way (6,000 a second), the bit
 * rate of the 48&nbsp;kHz one-bit DFPWM audio a Radio Telephone call sends on the same
 * channel. A message arrives whole, as one {@code comms_relay_data} event, once its last
 * character is across; the sender hears {@code comms_relay_data_sent}.</p>
 *
 * <p>A link closes when a computer closes it, when the two exchanges can no longer trunk
 * (power, antennas, reach, lock, band), after {@link #IDLE_TICKS} with nothing sent either
 * way, or when either exchange goes. Links are not saved: a world load ends them.</p>
 */
final class RelayDataLinks {

    /** Characters a tick each way: 6,000 a second, one DFPWM voice channel's bit rate. */
    static final int BYTES_PER_TICK = 300;
    /** Longest message one sendData takes. */
    static final int MAX_MESSAGE = 64 * 1024;
    /** Most characters waiting to go out on one link. */
    static final int MAX_QUEUED = 256 * 1024;
    /** A link with nothing sent either way for this long closes (60 s). */
    static final int IDLE_TICKS = 1200;

    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);

    /** One message going out: the text and how much of it is across. */
    private static final class Outgoing {
        final String text;
        int sent;

        Outgoing(String text) {
            this.text = text;
        }
    }

    /** One end of a link. Both ends share the id and the channel. */
    static final class Link {
        final int id;
        final BlockPos partner;
        final int channel;
        final boolean opener;
        final ArrayDeque<Outgoing> queue = new ArrayDeque<>();
        int queued;
        long sentBytes;
        long receivedBytes;
        long lastActive;

        Link(int id, BlockPos partner, int channel, boolean opener, long now) {
            this.id = id;
            this.partner = partner.immutable();
            this.channel = channel;
            this.opener = opener;
            this.lastActive = now;
        }
    }

    private final CommsRelayBlockEntity relay;
    private final Map<Integer, Link> links = new LinkedHashMap<>();

    RelayDataLinks(CommsRelayBlockEntity relay) {
        this.relay = relay;
    }

    boolean isEmpty() {
        return links.isEmpty();
    }

    boolean usesChannel(int ch) {
        for (Link link : links.values()) {
            if (link.channel == ch) {
                return true;
            }
        }
        return false;
    }

    List<Link> links() {
        return List.copyOf(links.values());
    }

    /**
     * Opens a link to an exchange with station ID {@code target}. Returns the link, or null
     * with {@code why[0]} set to the reason ("no_id", "self", "not_found", "off",
     * "no_reply", "no_channel").
     */
    Link open(ServerLevel server, int target, String[] why) {
        if (target <= CommsRelayBlockEntity.NO_ID || target > CommsRelayBlockEntity.MAX_ID) {
            why[0] = "no_id";
            return null;
        }
        if (!relay.isOn() || relay.txLevel() <= 0) {
            why[0] = "off";
            return null;
        }
        List<CommsRelayBlockEntity> found = CommsRelays.withId(server, target, relay);
        if (found.isEmpty()) {
            why[0] = target == relay.stationId() ? "self" : "not_found";
            return null;
        }
        why[0] = "no_reply";
        for (CommsRelayBlockEntity other : found) {
            if (!relay.canTrunk(server, other)) {
                continue;
            }
            int ch = relay.freeTrunkChannel(server, other, -1);
            if (ch < 0) {
                why[0] = "no_channel";
                continue;
            }
            long now = server.getGameTime();
            int id = NEXT_ID.getAndIncrement();
            Link mine = new Link(id, other.getBlockPos(), ch, true, now);
            links.put(id, mine);
            other.dataLinks().links.put(id, new Link(id, relay.getBlockPos(), ch, false, now));
            relay.dataLinksChanged();
            other.dataLinksChanged();
            ComputerLinkBehaviour.event(relay, "comms_relay_data_open", id, other.stationId(), ch, true);
            ComputerLinkBehaviour.event(other, "comms_relay_data_open", id, relay.stationId(), ch, false);
            return mine;
        }
        return null;
    }

    /** Queues {@code text} on link {@code id}. Null when queued, else why not ("no_link", "too_long", "full"). */
    String send(int id, String text, long now) {
        Link link = links.get(id);
        if (link == null) {
            return "no_link";
        }
        if (text.length() > MAX_MESSAGE) {
            return "too_long";
        }
        if (link.queued + text.length() > MAX_QUEUED) {
            return "full";
        }
        link.queue.add(new Outgoing(text));
        link.queued += text.length();
        link.lastActive = now;
        return null;
    }

    /** Closes link {@code id} at both ends. False when there is no such link. */
    boolean close(ServerLevel server, int id, String reason) {
        Link link = links.get(id);
        if (link == null) {
            return false;
        }
        if (server.isLoaded(link.partner) && server.getBlockEntity(link.partner) instanceof CommsRelayBlockEntity partner) {
            partner.dataLinks().drop(id, reason);
        }
        drop(id, reason);
        return true;
    }

    /** Closes every link (the exchange went off or away). */
    void closeAll(ServerLevel server, String reason) {
        for (Link link : List.copyOf(links.values())) {
            close(server, link.id, reason);
        }
    }

    /** This end only: forgets the link and tells the computers. */
    private void drop(int id, String reason) {
        if (links.remove(id) != null) {
            relay.dataLinksChanged();
            ComputerLinkBehaviour.event(relay, "comms_relay_data_close", id, reason);
        }
    }

    /** Whether the far end of {@code link} is still there and the two can still trunk. */
    private boolean alive(ServerLevel server, Link link) {
        return server.isLoaded(link.partner)
                && server.getBlockEntity(link.partner) instanceof CommsRelayBlockEntity partner
                && partner.dataLinks().links.containsKey(link.id)
                && relay.inBand(link.channel) && partner.inBand(link.channel)
                && relay.canTrunk(server, partner);
    }

    /** Drops links that can't go on: the far end gone, the radio path lost, idle too long. */
    void check(ServerLevel server) {
        long now = server.getGameTime();
        for (Link link : List.copyOf(links.values())) {
            if (!alive(server, link)) {
                close(server, link.id, "lost");
            } else if (now - link.lastActive > IDLE_TICKS) {
                close(server, link.id, "idle");
            }
        }
    }

    /** One tick: each link moves up to {@link #BYTES_PER_TICK} characters of its queue across. */
    void tick(ServerLevel server) {
        if (links.isEmpty()) {
            return;
        }
        long now = server.getGameTime();
        for (Link link : List.copyOf(links.values())) {
            int budget = BYTES_PER_TICK;
            while (budget > 0 && !link.queue.isEmpty()) {
                Outgoing out = link.queue.peekFirst();
                int step = Math.min(budget, out.text.length() - out.sent);
                out.sent += step;
                budget -= step;
                link.sentBytes += step;
                link.queued -= step;
                link.lastActive = now;
                if (out.sent < out.text.length()) {
                    break;
                }
                link.queue.pollFirst();
                if (server.getBlockEntity(link.partner) instanceof CommsRelayBlockEntity partner) {
                    partner.dataLinks().arrive(link.id, relay.stationId(), out.text, now);
                }
                ComputerLinkBehaviour.event(relay, "comms_relay_data_sent", link.id, link.queued);
                if (out.text.isEmpty()) {
                    budget--; // an empty message still takes a moment of air
                }
            }
        }
    }

    /** A whole message has come in on link {@code id} from station {@code fromId}. */
    private void arrive(int id, int fromId, String text, long now) {
        Link link = links.get(id);
        if (link == null) {
            return;
        }
        link.receivedBytes += text.length();
        link.lastActive = now;
        ComputerLinkBehaviour.event(relay, "comms_relay_data", id, fromId, text);
    }

    /** What a computer sees of the links, one map each. */
    List<Map<String, Object>> describe(ServerLevel server) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Link link : links.values()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", link.id);
            entry.put("channel", link.channel);
            int partnerId = server.getBlockEntity(link.partner) instanceof CommsRelayBlockEntity partner
                    ? partner.stationId() : CommsRelayBlockEntity.NO_ID;
            if (partnerId != CommsRelayBlockEntity.NO_ID) {
                entry.put("partnerId", partnerId);
            }
            entry.put("opener", link.opener);
            entry.put("queued", link.queued);
            entry.put("sent", link.sentBytes);
            entry.put("received", link.receivedBytes);
            entry.put("idle", (int) Math.max(0, server.getGameTime() - link.lastActive));
            out.add(entry);
        }
        return out;
    }
}
