package com.cio.createinteroperable.computer.ccee;

import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.ccee.CommsRelayBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.cio.createinteroperable.api.computer.ccee.CioPeripheral;

/**
 * The Radio Telephone Exchange as a computer peripheral, type {@code cio_comms_relay},
 * cabled from its data pin (the middle connector on top). Reads and sets everything its
 * screen does (label, band, TX level, area code, on/off, station ID, lock), pings another
 * station ID, lists the calls it carries and the phones it serves, and can end a call.
 *
 * <p>Events, on mounted computers: {@code comms_relay_call(name, channel, radioNumber,
 * wiredNumber)} when a radio call takes a channel, {@code comms_relay_trunk(name, channel,
 * wiredNumber, farNumber, partnerId)} when a trunk call does, {@code comms_relay_end(name,
 * channel)} when either frees it, {@code comms_relay_ping(name, id, result, margin)} when a
 * ping's answer comes back and {@code comms_relay_pinged(name, fromId)} on the far end.</p>
 *
 * <p>Data links ({@link #openData}): two exchanges carry text between the computers cabled
 * to them on a channel of their shared band, at {@link CommsRelayBlockEntity#dataBytesPerSecond()}
 * characters a second each way. Events: {@code comms_relay_data_open(name, link, partnerId,
 * channel, opener)}, {@code comms_relay_data(name, link, fromId, text)} (one whole message),
 * {@code comms_relay_data_sent(name, link, queued)} and {@code comms_relay_data_close(name,
 * link, reason)} with reason "closed", "lost", "idle", "off" or "gone".</p>
 */
final class CommsRelayPeripheral extends CioPeripheral {

    private final CommsRelayBlockEntity relay;

    CommsRelayPeripheral(SmartBlockEntity be, CommsRelayBlockEntity relay) {
        super(be);
        this.relay = relay;
    }

    @Override
    public String getType() {
        return "cio_comms_relay";
    }

    // --- settings ---------------------------------------------------------------

    @LuaFunction(mainThread = true)
    public String getLabel() throws LuaException {
        checkPresent();
        return relay.label();
    }

    /** At most 16 characters. */
    @LuaFunction(mainThread = true)
    public void setLabel(String label) throws LuaException {
        checkPresent();
        relay.setLabel(label);
    }

    /** The band: its lowest channel, its highest, and its width. */
    @LuaFunction(mainThread = true)
    public Object[] getBand() throws LuaException {
        checkPresent();
        return new Object[]{relay.channel(), relay.lastChannel(), relay.bandWidth()};
    }

    /** setBand(low, high): 0-6000, at most 32 channels wide. Returns the band it settled on. */
    @LuaFunction(mainThread = true)
    public Object[] setBand(int low, int high) throws LuaException {
        checkPresent();
        if (high < low) {
            throw new LuaException("high must not be below low");
        }
        relay.setRadioTuning(new RadioTuning(low, relay.txLevel(), high - low + 1));
        return getBand();
    }

    @LuaFunction(mainThread = true)
    public int getLevel() throws LuaException {
        checkPresent();
        return relay.txLevel();
    }

    /** 0-32, as the Radio Modem's (0 is silent: no calls). */
    @LuaFunction(mainThread = true)
    public int setLevel(int level) throws LuaException {
        checkPresent();
        relay.setRadioTuning(new RadioTuning(relay.channel(), level, relay.bandWidth()));
        return relay.txLevel();
    }

    @LuaFunction
    public int getMaxLevel() {
        return RadioTuning.MAX_LEVEL;
    }

    /** The area code it serves, or nil when it serves every area. */
    @LuaFunction(mainThread = true)
    public Object getAreaCode() throws LuaException {
        checkPresent();
        return relay.areaCode() == CommsRelayBlockEntity.ANY_AREA ? null : relay.areaCode();
    }

    /** setAreaCode(0-999), or setAreaCode() / setAreaCode(nil) to serve every area. */
    @LuaFunction(mainThread = true)
    public void setAreaCode(Optional<Integer> areaCode) throws LuaException {
        checkPresent();
        int code = areaCode.orElse(CommsRelayBlockEntity.ANY_AREA);
        if (code > CommsRelayBlockEntity.MAX_AREA) {
            throw new LuaException("area code must be 0-999 or nil");
        }
        relay.setAreaCode(code);
    }

    @LuaFunction(mainThread = true)
    public boolean isEnabled() throws LuaException {
        checkPresent();
        return relay.isEnabled();
    }

    /** The on/off switch; switching off drops every call it carries. */
    @LuaFunction(mainThread = true)
    public void setEnabled(boolean enabled) throws LuaException {
        checkPresent();
        relay.setEnabled(enabled);
    }

    /** Its station ID, or nil when none is set. */
    @LuaFunction(mainThread = true)
    public Object getId() throws LuaException {
        checkPresent();
        return relay.stationId() == CommsRelayBlockEntity.NO_ID ? null : relay.stationId();
    }

    /** setId(1-9999), or setId() / setId(nil) to clear it. */
    @LuaFunction(mainThread = true)
    public void setId(Optional<Integer> id) throws LuaException {
        checkPresent();
        relay.setStationId(checkId(id));
    }

    /** The station ID it alone trunks with, or nil when unlocked. */
    @LuaFunction(mainThread = true)
    public Object getLock() throws LuaException {
        checkPresent();
        return relay.isLocked() ? relay.lockId() : null;
    }

    /** lock(1-9999): trunk only with the exchange(s) bearing that ID; lock() / lock(nil) unlocks. */
    @LuaFunction(mainThread = true)
    public void lock(Optional<Integer> id) throws LuaException {
        checkPresent();
        relay.setLockId(checkId(id));
    }

    @LuaFunction(mainThread = true)
    public void unlock() throws LuaException {
        checkPresent();
        relay.setLockId(CommsRelayBlockEntity.NO_ID);
    }

    private static int checkId(Optional<Integer> id) throws LuaException {
        int value = id.orElse(CommsRelayBlockEntity.NO_ID);
        if (value < 0 || value > CommsRelayBlockEntity.MAX_ID) {
            throw new LuaException("ID must be 1-" + CommsRelayBlockEntity.MAX_ID + " or nil");
        }
        return value;
    }

    /**
     * Pings the exchange(s) with station ID {@code id}. The answer comes about a second
     * later as a {@code comms_relay_ping} event, and from {@link #getPing}.
     */
    @LuaFunction(mainThread = true)
    public void ping(int id) throws LuaException {
        checkPresent();
        if (id < 1 || id > CommsRelayBlockEntity.MAX_ID) {
            throw new LuaException("ID must be 1-" + CommsRelayBlockEntity.MAX_ID);
        }
        relay.ping(id);
    }

    /** The last ping: the ID pinged, the answer ("ok", "no_reply", ...; "pinging" while out), the margin in blocks. */
    @LuaFunction(mainThread = true)
    public Object[] getPing() throws LuaException {
        checkPresent();
        return new Object[]{relay.pingTarget(), relay.pingResult().key(), relay.pingMargin()};
    }

    // --- state --------------------------------------------------------------------

    @LuaFunction(mainThread = true)
    public boolean isPowered() throws LuaException {
        checkPresent();
        return relay.isPowered();
    }

    /** Antennas on the TX and RX pins, and the TX reach in blocks (before path loss). */
    @LuaFunction(mainThread = true)
    public Object[] getAntennas() throws LuaException {
        checkPresent();
        return new Object[]{relay.txAntennas(), relay.rxAntennas(), Math.round(relay.reach())};
    }

    /**
     * Per call carried, by channel: {@code {channel=, radio=, wired=, state=}} for a radio
     * phone's; {@code {channel=, trunk=true, wired=, far=, partnerId=, state=}} for a trunk
     * call ({@code wired} on this tap, {@code far} on the partner's).
     */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getCalls() throws LuaException {
        checkPresent();
        List<Map<String, Object>> out = new ArrayList<>();
        for (CommsRelayBlockEntity.LegInfo leg : relay.legInfo()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("channel", leg.channel());
            if (leg.isData()) {
                entry.put("data", true);
                if (leg.trunkId() != CommsRelayBlockEntity.NO_ID) {
                    entry.put("partnerId", leg.trunkId());
                }
            } else if (leg.isTrunk()) {
                entry.put("trunk", true);
                entry.put("wired", leg.wiredNumber());
                entry.put("far", leg.radioNumber());
                if (leg.trunkId() != CommsRelayBlockEntity.NO_ID) {
                    entry.put("partnerId", leg.trunkId());
                }
            } else {
                entry.put("radio", leg.radioNumber());
                entry.put("wired", leg.wiredNumber());
            }
            entry.put("state", leg.state());
            out.add(entry);
        }
        return out;
    }

    // --- data links -------------------------------------------------------------------

    /**
     * Opens a data link to the exchange(s) with station ID {@code id}, on a free channel both
     * bands share. Returns the link number and its channel, or nil and why: "no_id", "self",
     * "not_found", "off", "no_reply" (out of reach, locked or no shared band) or "no_channel".
     * The far exchange's computers get {@code comms_relay_data_open} too.
     */
    @LuaFunction(mainThread = true)
    public MethodResult openData(int id) throws LuaException {
        checkPresent();
        Object[] result = relay.openDataLink(id);
        return MethodResult.of(result[0], result[1]);
    }

    /**
     * Queues {@code text} on data link {@code link}; it arrives whole at the far end as one
     * {@code comms_relay_data} event once it has crossed at the link's rate. Returns true, or
     * false and why: "no_link", "too_long" (over 64 KiB) or "full" (256 KiB already waiting).
     */
    @LuaFunction(mainThread = true)
    public MethodResult sendData(int link, String text) throws LuaException {
        checkPresent();
        String why = relay.sendData(link, text);
        return why == null ? MethodResult.of(true) : MethodResult.of(false, why);
    }

    /** Closes data link {@code link} at both ends. False when there is no such link. */
    @LuaFunction(mainThread = true)
    public boolean closeData(int link) throws LuaException {
        checkPresent();
        return relay.closeDataLink(link);
    }

    /** The open data links: {@code {id=, channel=, partnerId=, opener=, queued=, sent=, received=, idle=}} each. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> getDataLinks() throws LuaException {
        checkPresent();
        return relay.describeDataLinks();
    }

    /** Characters a second a data link carries each way, and the longest message. */
    @LuaFunction
    public MethodResult getDataRate() {
        return MethodResult.of(CommsRelayBlockEntity.dataBytesPerSecond(), CommsRelayBlockEntity.maxDataMessage());
    }

    /** Channels carrying a call, and the band's width (the most calls at once). */
    @LuaFunction(mainThread = true)
    public Object[] getChannelsInUse() throws LuaException {
        checkPresent();
        return new Object[]{relay.channelsInUse(), relay.bandWidth()};
    }

    /** Ends the call on {@code channel}. False when nothing is on it. */
    @LuaFunction(mainThread = true)
    public boolean hangUp(int channel) throws LuaException {
        checkPresent();
        return relay.hangUp(channel);
    }

    /** Radio phones it hears now: {@code {number=, label=, busy=}} each. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> listRadioPhones() throws LuaException {
        checkPresent();
        return phones(relay.heardRadioPhones());
    }

    /** Wired phones on its tap (in its area): {@code {number=, label=, busy=}} each. */
    @LuaFunction(mainThread = true)
    public List<Map<String, Object>> listWiredPhones() throws LuaException {
        checkPresent();
        return phones(relay.wiredPhones());
    }

    private static List<Map<String, Object>> phones(List<TelephoneNode> nodes) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (TelephoneNode node : nodes) {
            if (node.getOwnNumberText().isEmpty()) {
                continue;
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("number", node.ownNumber());
            entry.put("label", node.getLabel());
            entry.put("busy", node.isBusy());
            out.add(entry);
        }
        return out;
    }

    /** Everything at once (one tick): label, band, level, area, switch, power, antennas, calls. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() throws LuaException {
        checkPresent();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("label", relay.label());
        out.put("low", relay.channel());
        out.put("high", relay.lastChannel());
        out.put("width", relay.bandWidth());
        out.put("level", relay.txLevel());
        if (relay.areaCode() != CommsRelayBlockEntity.ANY_AREA) {
            out.put("areaCode", relay.areaCode());
        }
        out.put("enabled", relay.isEnabled());
        if (relay.stationId() != CommsRelayBlockEntity.NO_ID) {
            out.put("id", relay.stationId());
        }
        if (relay.isLocked()) {
            out.put("lock", relay.lockId());
        }
        out.put("trunkReady", relay.trunkReady());
        out.put("powered", relay.isPowered());
        out.put("voltage", Math.round(relay.voltage() * 10) / 10.0);
        out.put("txAntennas", relay.txAntennas());
        out.put("rxAntennas", relay.rxAntennas());
        out.put("reach", Math.round(relay.reach()));
        out.put("radioAvailable", relay.radioAvailable());
        out.put("inUse", relay.channelsInUse());
        out.put("calls", getCalls());
        return out;
    }
}
