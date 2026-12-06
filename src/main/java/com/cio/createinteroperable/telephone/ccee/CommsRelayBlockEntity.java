package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.pole.PoleAppliance;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.message.AirMessages;
import com.cio.createinteroperable.radio.station.StationIds;
import com.cio.createinteroperable.radio.station.RadioLinks;
import com.cio.createinteroperable.radio.station.RadioStation;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.cio.createinteroperable.telephone.RadioTunable;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import com.cio.createinteroperable.telephone.cee.TelephoneDevice;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.newclear.ccceaddon.lua.CEEPeripheralSource;
import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.cio.createinteroperable.telephone.ccee.client.CommsRelayClient;
import com.cio.createinteroperable.telephone.ccee.client.CommsRelaySoundClient;

/**
 * The Radio Telephone Exchange ({@code comms_relay}): joins Radio Telephones to the old
 * wired phone network, as a real radiotelephone exchange joins a mobile radio system to
 * the telephone exchange. Its TX / RX pins are cabled to antennas like a Radio Telephone's,
 * its tap (bottom) is wired to the phones' tap network like any CIO phone's.
 *
 * <ul>
 *   <li>A radio phone dials a wired phone's number: when an exchange hears it on its band
 *   (the phone's paging channel inside the band, a radio link both ways) and the
 *   exchange's tap reaches that phone, the call goes through ({@link CommsRelays}).</li>
 *   <li>A wired phone dials a radio phone's number: the same, the other way.</li>
 *   <li>A wired phone dials a wired phone on another exchange's tap: when the two
 *   exchanges hear each other on a shared part of their bands, the call goes over that
 *   trunk ({@link #canTrunk}).</li>
 *   <li>Each call takes its own channel of the band: the highest one free at both ends, as a
 *   direct radio call picks ({@link #claim}, {@link #claimTrunk}); the exchange transmits
 *   on every channel it carries a call on, so other transmitters see them busy. A full band
 *   answers busy.</li>
 * </ul>
 *
 * <p>Settings: label, band (start + width) and TX level ({@link RadioTuning}, the two knobs
 * turn the start and the level as on the addon's Radio Modem, {@link CommsRelayClient}), area code (only wired phones
 * with it are served; -1 serves every area), an on/off switch, a station ID and a lock: locked
 * to an ID, it trunks only with the exchange(s) bearing it (radio phones are served as
 * before). {@link #ping} tests the radio path to another station ID. A {@code cio_comms_relay}
 * peripheral on the data pin. Supply 12&ndash;240 V, a constant-power load.</p>
 *
 * <p>While on it sounds like the addon's Electric Computer: startup, fan, shutdown
 * ({@link CommsRelaySoundClient}, client) and its random chatter ({@link #chatter}, server).</p>
 */
public class CommsRelayBlockEntity extends SmartBlockEntity
        implements IHaveHoveringInformation, CEEPeripheralSource, RadioStation, RadioTunable {
    /** What it draws with no call: its electronics and the lit visor. */
    static final double BASE_WATTS = 10.0;
    static final double ANTENNA_WATTS = RadioTelephoneBlockEntity.ANTENNA_WATTS;
    /** Powered from here: 10.5 V as shipped, 0.875× the mains centre under a grid standard. */
    static final float POWERED_VOLTS = (float) com.cio.createinteroperable.grid.GridStandard.mainsBand(10.5, com.cio.createinteroperable.grid.GridStandard.BAND_POWERED);
    /** Shut-down limit: 252 V as shipped, 2× the mains centre under a grid standard. */
    static final float MAX_VOLTS = (float) com.cio.createinteroperable.grid.GridStandard.mainsBand(252, com.cio.createinteroperable.grid.GridStandard.BAND_LIMIT);
    public static final int MAX_LABEL = 16;
    public static final int ANY_AREA = -1;
    public static final int MAX_AREA = 999;
    /** No station ID set; as a lock, unlocked. */
    public static final int NO_ID = 0;
    public static final int MAX_ID = 9999;
    /** How long a ping is out before its answer comes back, and how often an unsure one is retried. */
    private static final int PING_TICKS = 20;
    private static final int PING_RETRY_TICKS = 5;
    private static final int PING_RETRIES = 3;
    private static final int TRUNK_LAMP_EVERY_TICKS = 20;
    private static final int TAP_CACHE_TICKS = 20;
    private static final int CHECK_LEGS_EVERY_TICKS = 5;
    private static final int ADOPT_EVERY_TICKS = 20;
    private static final float KNOB_EASE = 0.35f;
    /**
     * Computer chatter, as the ComputerCraft CEE Addon's Electric Computer makes it (its
     * {@code CEEComputerDevice}, 1.0.0+314b2cb): first once the startup sound is over, then
     * every 15 s, at 0.85 volume.
     */
    private static final int CHATTER_FIRST_TICKS = 146;
    private static final int CHATTER_EVERY_TICKS = 300;
    private static final float CHATTER_VOLUME = 0.85f;
    private static final ResourceLocation CHATTER = ResourceLocation.fromNamespaceAndPath("computercraft_cee_addon", "random_com_sounds");

    /** One call carried: the radio phone, the wired phone, the channel of the band it is on. */
    record Leg(BlockPos radio, BlockPos wired, int channel) {
    }

    /** One trunk call carried: the wired phone on this tap, the one on the partner's tap, the partner, the channel. */
    record Trunk(BlockPos local, BlockPos far, BlockPos partner, int channel) {
    }

    /** A wired phone on this exchange's tap whose side of a call it puts on the air, and the call's channel. */
    record WiredSide(BlockPos phone, int channel) {
    }

    /**
     * What the client knows of a leg, for the screen and the goggles. On a trunk call
     * {@code radioNumber} is the far wired phone's and {@code trunkId} the partner's station
     * ID; on a radio call {@code trunkId} is -1. A data link ({@link RelayDataLinks}) has state
     * {@link #DATA_STATE}, no numbers, and the partner's station ID in {@code trunkId}.
     */
    public record LegInfo(int channel, String radioNumber, String wiredNumber, String state, int trunkId) {
        public boolean isData() {
            return DATA_STATE.equals(state);
        }

        public boolean isTrunk() {
            return trunkId >= 0 && !isData();
        }
    }

    /** {@link LegInfo#state()} of a computer data link. */
    public static final String DATA_STATE = "data";

    /** What a ping came to, best first; the name, lower-cased, is what Lua sees. */
    public enum PingResult {
        /** No ping sent yet. */
        NONE,
        PINGING,
        /** The two hear each other and would trunk. */
        OK,
        /** Both ends hear each other but a lock keeps them apart: this one is locked to another ID. */
        LOCKED,
        /** As {@link #LOCKED}, the far end locked to another ID. */
        REFUSED,
        /** The bands share no channel. */
        NO_BAND,
        /** The far end is off, unpowered or silent. */
        PARTNER_OFF,
        /** Out of reach (or its antennas can't hear this one's). */
        NO_REPLY,
        /** No loaded exchange has that ID. */
        NOT_FOUND,
        /** That is this exchange's own ID. */
        SELF,
        /** No ID to ping. */
        NO_ID,
        /** This one has no TX or RX antenna, or the radio isn't available. */
        NO_ANTENNA,
        /** This one is off, unpowered or silent. */
        OFF;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private final RadioLinks radio = new RadioLinks(this);
    /** Server: computer data links to other exchanges, each on its own channel. */
    private final RelayDataLinks dataLinks = new RelayDataLinks(this);
    @Nullable
    private CommsRelayDevice ceeDevice;

    private String label = "";
    private int channel = RadioTuning.MIN_CHANNEL;
    private int bandWidth = 4;
    private int txLevel = RadioTuning.DEFAULT_LEVEL;
    private int areaCode = ANY_AREA;
    private boolean enabled = true;
    private int stationId = NO_ID;
    private int lockId = NO_ID;
    /** Keeps its chunk loaded and ticking, as a Radio Telephone can ({@link RadioChunkLoading}). */
    private boolean keepLoaded;

    /** Server: the calls carried, by radio phone. */
    private final Map<BlockPos, Leg> legs = new LinkedHashMap<>();
    /** Server: the trunk calls carried, by the wired phone on this tap. */
    private final Map<BlockPos, Trunk> trunks = new LinkedHashMap<>();
    /** The wired sides of carried calls it has on the air, by wired phone. Server thread. */
    private final Map<BlockPos, CallOnAir> broadcasts = new HashMap<>();
    /** Server: ticks until the ping out comes back (0: none out), and retries left for an unsure answer. */
    private int pingTicks;
    private int pingRetries;
    /** Server: whether the tap reaches a phone, by its position: (game time checked, answer). */
    private final Map<BlockPos, long[]> tapCache = new HashMap<>();

    /** Synced. */
    private boolean powered;
    private double voltage;
    private int txAntennas;
    private int rxAntennas;
    private double reach;
    private boolean radioAvailable = true;
    private List<LegInfo> legInfo = List.of();
    /** The last ping: the ID pinged, the answer, the weaker way's margin in blocks (OK only). */
    private int pingTarget = NO_ID;
    private PingResult pingResult = PingResult.NONE;
    private int pingMargin;
    /** Whether it could trunk with another exchange now (the LINK lamp). */
    private boolean trunkReady;

    /** Server: ticks to the next chatter; whether it was on last tick. */
    private int chatterTimer;
    private boolean chatterWasOn;

    /** Client: the knobs' angles, eased. */
    private float freqKnob = Float.NaN, prevFreqKnob, levelKnob = Float.NaN, prevLevelKnob;

    public CommsRelayBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    // --- settings ---------------------------------------------------------------

    public String label() {
        return label;
    }

    public int channel() {
        return channel;
    }

    public int bandWidth() {
        return bandWidth;
    }

    /** The band's last (highest) channel. */
    public int lastChannel() {
        return channel + bandWidth - 1;
    }

    public int areaCode() {
        return areaCode;
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public RadioTuning radioTuning() {
        return new RadioTuning(channel, txLevel, bandWidth);
    }

    /** A retune moves the band: calls on channels outside it drop at the next check. */
    @Override
    public void setRadioTuning(RadioTuning tuning) {
        channel = tuning.channel();
        txLevel = tuning.level();
        bandWidth = tuning.width();
        changed();
    }

    public void setLabel(String label) {
        String clean = label == null ? "" : label.strip();
        this.label = clean.length() > MAX_LABEL ? clean.substring(0, MAX_LABEL) : clean;
        changed();
    }

    /** {@link #ANY_AREA} (or anything negative) serves every area code. */
    public void setAreaCode(int areaCode) {
        this.areaCode = areaCode < 0 ? ANY_AREA : Math.min(MAX_AREA, areaCode);
        changed();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        changed();
    }

    /** Its station ID, 1-{@link #MAX_ID}, or {@link #NO_ID}. Several may share one: a ping or lock then means any of them. */
    public int stationId() {
        return stationId;
    }

    public void setStationId(int id) {
        stationId = clampId(id);
        changed();
    }

    /** The station ID it alone trunks with, or {@link #NO_ID} when it trunks with any exchange it hears. */
    public int lockId() {
        return lockId;
    }

    public boolean isLocked() {
        return lockId != NO_ID;
    }

    /** Locks it to {@code id} ({@link #NO_ID} unlocks); trunk calls to any other exchange drop at the next check. */
    public void setLockId(int id) {
        lockId = clampId(id);
        changed();
    }

    public boolean keepsChunkLoaded() {
        return keepLoaded;
    }

    /** Holds (or lets go of) its chunk: it then carries calls, trunks and pings with nobody near. */
    public void setKeepChunkLoaded(boolean keep) {
        if (keep == keepLoaded) {
            return;
        }
        keepLoaded = keep;
        if (level instanceof ServerLevel server && RadioChunkLoading.allowed()) {
            RadioChunkLoading.hold(server, worldPosition, keep);
        }
        changed();
    }

    /** Takes the chunk ticket back on load (it is saved with the world; holding it again is harmless). */
    @Override
    public void initialize() {
        super.initialize();
        if (keepLoaded && level instanceof ServerLevel server && RadioChunkLoading.allowed()) {
            RadioChunkLoading.hold(server, worldPosition, true);
        }
    }

    public static int clampId(int id) {
        return id < 0 || id > MAX_ID ? NO_ID : id;
    }

    /** A station ID as shown: four digits, or "----" for none. */
    public static String formatId(int id) {
        return id == NO_ID ? "----" : String.format("%04d", id);
    }

    private void changed() {
        setChanged();
        notifyUpdate();
    }

    // --- RadioStation -------------------------------------------------------------

    @Override
    public int txLevel() {
        return txLevel;
    }

    @Override
    public RadioLinks radioLinks() {
        return radio;
    }

    @Override
    public int txNode() {
        return CommsRelayDevice.TX;
    }

    @Override
    public int rxNode() {
        return CommsRelayDevice.RX;
    }

    @Override
    public boolean transmitsOn(int ch) {
        if (!isOn()) {
            return false;
        }
        for (Leg leg : legs.values()) {
            if (leg.channel() == ch) {
                return true;
            }
        }
        for (Trunk trunk : trunks.values()) {
            if (trunk.channel() == ch) {
                return true;
            }
        }
        return false;
    }

    // --- state -------------------------------------------------------------------

    public boolean isPowered() {
        return powered;
    }

    /** Powered and switched on: carries calls. */
    public boolean isOn() {
        return powered && enabled;
    }

    public double voltage() {
        return voltage;
    }

    public int txAntennas() {
        return txAntennas;
    }

    public int rxAntennas() {
        return rxAntennas;
    }

    public double reach() {
        return reach;
    }

    public boolean radioAvailable() {
        return radioAvailable;
    }

    /** The calls carried now (client: as last synced). */
    public List<LegInfo> legInfo() {
        return legInfo;
    }

    /** Channels of the band carrying a call now. */
    public int channelsInUse() {
        return legInfo.size();
    }

    public int pingTarget() {
        return pingTarget;
    }

    public PingResult pingResult() {
        return pingResult;
    }

    /** Blocks of margin on the weaker way of the last good ping. */
    public int pingMargin() {
        return pingMargin;
    }

    /** Whether it could trunk with another exchange now (client: as last synced). */
    public boolean trunkReady() {
        return trunkReady;
    }

    /** Trunk calls carried now (client: as last synced). */
    public int trunksInUse() {
        int n = 0;
        for (LegInfo leg : legInfo) {
            if (leg.isTrunk()) {
                n++;
            }
        }
        return n;
    }

    boolean carries(RadioTelephoneBlockEntity phone) {
        return legs.containsKey(phone.getBlockPos());
    }

    boolean carriesTrunk(TelephoneNode wired) {
        return trunks.containsKey(wired.telephonePos());
    }

    /** Whether it carries {@code local}'s trunk call through {@code partner}. */
    boolean trunks(TelephoneNode local, CommsRelayBlockEntity partner) {
        Trunk trunk = trunks.get(local.telephonePos());
        return trunk != null && trunk.partner().equals(partner.worldPosition);
    }

    boolean inBand(int ch) {
        return ch >= channel && ch <= lastChannel();
    }

    /**
     * Whether this exchange can join {@code phone} (a radio phone) and {@code wired}: on and
     * transmitting, the wired phone in its area and on its tap, the radio phone's paging
     * channel in the band and a radio link both ways.
     */
    boolean canCarry(ServerLevel level, RadioTelephoneBlockEntity phone, TelephoneNode wired) {
        return isOn() && txLevel > 0 && radio.available()
                && phone.isPowered() && phone.txLevel() > 0 && inBand(phone.channel())
                && serves(level, wired)
                && radio.reaches(level, phone.radioLinks());
    }

    /**
     * Whether it serves phone {@code wired} off the air: its tap reaches it, in its area, and a
     * Radio Telephone on the RTI route has chosen this one (server).
     */
    boolean serves(ServerLevel level, TelephoneNode wired) {
        if (CommsRelays.onAir(wired)) {
            return false;
        }
        if (wired instanceof RadioTelephoneBlockEntity radio && !worldPosition.equals(radio.rtiPos())) {
            return false;
        }
        return reachesOnWire(level, wired);
    }

    /** Whether its tap reaches {@code phone}, in its area, whatever kind of phone it is (server). */
    boolean reachesOnWire(ServerLevel level, TelephoneNode phone) {
        return (areaCode == ANY_AREA || phone.getAreaCode() == areaCode) && tapReaches(level, phone.telephonePos());
    }

    /** Whether it may trunk with {@code other} as far as its lock goes: unlocked, or locked to {@code other}'s ID. */
    boolean admits(CommsRelayBlockEntity other) {
        return lockId == NO_ID || other.stationId == lockId;
    }

    /** Whether both ends transmit and carry calls now. */
    private boolean onAir() {
        return isOn() && txLevel > 0 && radio.available();
    }

    private boolean bandsMeet(CommsRelayBlockEntity other) {
        return Math.max(channel, other.channel) <= Math.min(lastChannel(), other.lastChannel());
    }

    /**
     * Whether this exchange and {@code other} can carry trunk calls between their taps:
     * both on and transmitting, a shared channel in their bands, neither locked to another ID,
     * and a radio link both ways.
     */
    boolean canTrunk(ServerLevel level, CommsRelayBlockEntity other) {
        return other != this && other.getLevel() == level && !other.isRemoved()
                && admits(other) && other.admits(this)
                && onAir() && other.onAir() && bandsMeet(other)
                && radio.reaches(level, other.radio);
    }

    /**
     * Puts wired phone {@code local}'s call to {@code far} (on {@code partner}'s tap) on a
     * channel both bands share: the highest one neither exchange uses and no other
     * transmitter reaches at either end. Both exchanges then carry it. False when none is free.
     */
    boolean claimTrunk(CommsRelayBlockEntity partner, TelephoneNode local, TelephoneNode far) {
        if (!(level instanceof ServerLevel server)) {
            return false;
        }
        Trunk current = trunks.get(local.telephonePos());
        if (current != null && current.far().equals(far.telephonePos()) && current.partner().equals(partner.worldPosition)) {
            return true;
        }
        int free = freeTrunkChannel(server, partner, -1);
        if (free < 0) {
            return false;
        }
        carryTrunk(partner, local, far, free);
        partner.carryTrunk(this, far, local, free);
        return true;
    }

    int freeTrunkChannel(ServerLevel server, CommsRelayBlockEntity partner, int preferred) {
        int low = Math.max(channel, partner.channel);
        int high = Math.min(lastChannel(), partner.lastChannel());
        Set<BlockPos> ours = Set.of(worldPosition, partner.worldPosition);
        List<Integer> order = new ArrayList<>();
        if (preferred >= low && preferred <= high) {
            order.add(preferred);
        }
        for (int ch = high; ch >= low; ch--) {
            if (ch != preferred) {
                order.add(ch);
            }
        }
        for (int ch : order) {
            if (usedBy(ch, null) || partner.usedBy(ch, null)) {
                continue;
            }
            if (radio.interference(server, ch, ours) <= 0 && partner.radio.interference(server, ch, ours) <= 0) {
                return ch;
            }
        }
        return -1;
    }

    private void carryTrunk(CommsRelayBlockEntity partner, TelephoneNode local, TelephoneNode far, int ch) {
        BlockPos at = local.telephonePos().immutable();
        Trunk old = trunks.put(at, new Trunk(at, far.telephonePos().immutable(), partner.worldPosition.immutable(), ch));
        if (old == null) {
            ComputerLinkBehaviour.event(this, "comms_relay_trunk", ch, local.ownNumber(), far.ownNumber(), partner.stationId);
        }
        syncLegs();
    }

    private void dropTrunk(Trunk trunk) {
        trunks.remove(trunk.local());
        ComputerLinkBehaviour.event(this, "comms_relay_end", trunk.channel());
        syncLegs();
    }

    /** Radio phones on this level it hears now: on its band, a radio link both ways (server). */
    public List<TelephoneNode> heardRadioPhones() {
        List<TelephoneNode> out = new ArrayList<>();
        if (level instanceof ServerLevel server && isOn() && radio.available()) {
            for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
                if (node instanceof RadioTelephoneBlockEntity phone && phone.onAir() && phone.getLevel() == server && phone.isPowered()
                        && inBand(phone.channel()) && phone.txLevel() > 0 && txLevel > 0 && radio.reaches(server, phone.radioLinks())) {
                    out.add(phone);
                }
            }
        }
        return out;
    }

    /** Wired phones on this level its tap reaches, in its area (server). */
    public List<TelephoneNode> wiredPhones() {
        List<TelephoneNode> out = new ArrayList<>();
        if (level instanceof ServerLevel server) {
            for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
                if (node instanceof net.minecraft.world.level.block.entity.BlockEntity be && be.getLevel() == server
                        && serves(server, node)) {
                    out.add(node);
                }
            }
        }
        return out;
    }

    private boolean tapReaches(ServerLevel level, BlockPos to) {
        long now = level.getGameTime();
        long[] cached = tapCache.get(to);
        if (cached != null && now - cached[0] < TAP_CACHE_TICKS && now >= cached[0]) {
            return cached[1] != 0;
        }
        boolean reaches = TelephoneDevice.tapReaches(level, worldPosition, to);
        if (tapCache.size() > 64) {
            tapCache.clear();
        }
        tapCache.put(to.immutable(), new long[]{now, reaches ? 1 : 0});
        return reaches;
    }

    /**
     * Puts {@code phone}'s call to {@code wired} on a channel of this band: the highest one
     * no other call here uses and no other transmitter reaches at either end (the phone's
     * own paging channel only when nothing else is left of its band). False when none is free.
     */
    boolean claim(RadioTelephoneBlockEntity phone, TelephoneNode wired) {
        if (!(level instanceof ServerLevel server)) {
            return false;
        }
        Leg current = legs.get(phone.getBlockPos());
        if (current != null && current.wired().equals(wired.telephonePos())) {
            phone.setCallChannel(current.channel());
            return true;
        }
        int free = freeChannel(server, phone, -1);
        if (free < 0) {
            return false;
        }
        carry(phone, wired, free);
        return true;
    }

    private int freeChannel(ServerLevel server, RadioTelephoneBlockEntity phone, int preferred) {
        int low = Math.max(channel, phone.channel());
        int high = Math.min(lastChannel(), phone.channel() + phone.bandWidth() - 1);
        if (low > high) {
            return -1;
        }
        Set<BlockPos> ours = Set.of(worldPosition, phone.getBlockPos());
        List<Integer> order = new ArrayList<>();
        if (preferred >= low && preferred <= high) {
            order.add(preferred);
        }
        for (int ch = high; ch >= low; ch--) {
            if (ch != phone.channel() && ch != preferred) {
                order.add(ch);
            }
        }
        if (phone.channel() >= low && phone.channel() != preferred) {
            order.add(phone.channel()); // paging: last resort
        }
        for (int ch : order) {
            if (usedBy(ch, phone.getBlockPos())) {
                continue;
            }
            if (radio.interference(server, ch, ours) <= 0 && phone.radioLinks().interference(server, ch, ours) <= 0) {
                return ch;
            }
        }
        return -1;
    }

    /** Whether a call here other than radio phone {@code except}'s (null: any) is on channel {@code ch}. */
    private boolean usedBy(int ch, @Nullable BlockPos except) {
        for (Leg leg : legs.values()) {
            if (leg.channel() == ch && !leg.radio().equals(except)) {
                return true;
            }
        }
        for (Trunk trunk : trunks.values()) {
            if (trunk.channel() == ch) {
                return true;
            }
        }
        return dataLinks.usesChannel(ch);
    }

    // --- computer data links ----------------------------------------------------------

    RelayDataLinks dataLinks() {
        return dataLinks;
    }

    /** A data link opened or closed: the legs readout follows. */
    void dataLinksChanged() {
        syncLegs();
    }

    /**
     * A computer opens a data link to the exchange(s) with station ID {@code target}.
     * Returns {link id, channel}, or {null, why} ({@link RelayDataLinks#open}).
     */
    public Object[] openDataLink(int target) {
        if (!(level instanceof ServerLevel server)) {
            return new Object[]{null, "off"};
        }
        String[] why = {"no_reply"};
        RelayDataLinks.Link link = dataLinks.open(server, target, why);
        return link == null ? new Object[]{null, why[0]} : new Object[]{link.id, link.channel};
    }

    /** Queues {@code text} on data link {@code id}: null when queued, else why not. */
    @Nullable
    public String sendData(int id, String text) {
        return level == null ? "no_link" : dataLinks.send(id, text, level.getGameTime());
    }

    public boolean closeDataLink(int id) {
        return level instanceof ServerLevel server && dataLinks.close(server, id, "closed");
    }

    /** Characters a second a data link carries each way. */
    public static int dataBytesPerSecond() {
        return RelayDataLinks.BYTES_PER_TICK * 20;
    }

    /** Longest message one sendData takes. */
    public static int maxDataMessage() {
        return RelayDataLinks.MAX_MESSAGE;
    }

    public List<java.util.Map<String, Object>> describeDataLinks() {
        return level instanceof ServerLevel server ? dataLinks.describe(server) : List.of();
    }

    private void carry(RadioTelephoneBlockEntity phone, TelephoneNode wired, int ch) {
        BlockPos at = phone.getBlockPos().immutable();
        boolean fresh = !legs.containsKey(at);
        legs.put(at, new Leg(at, wired.telephonePos().immutable(), ch));
        phone.setCallChannel(ch);
        if (fresh) {
            ComputerLinkBehaviour.event(this, "comms_relay_call", ch, phone.ownNumber(), wired.ownNumber());
        }
        syncLegs();
    }

    private void drop(Leg leg) {
        legs.remove(leg.radio());
        ComputerLinkBehaviour.event(this, "comms_relay_end", leg.channel());
        syncLegs();
    }

    /** A computer ends the call on {@code ch}. False when nothing is on it. */
    public boolean hangUp(int ch) {
        if (!(level instanceof ServerLevel server)) {
            return false;
        }
        for (Leg leg : List.copyOf(legs.values())) {
            if (leg.channel() == ch) {
                if (server.getBlockEntity(leg.radio()) instanceof RadioTelephoneBlockEntity phone) {
                    phone.telephoneCore().computerHangUp();
                }
                drop(leg);
                return true;
            }
        }
        for (Trunk trunk : List.copyOf(trunks.values())) {
            if (trunk.channel() == ch) {
                for (BlockPos end : new BlockPos[]{trunk.local(), trunk.far()}) {
                    TelephoneNode phone = TelephoneRegistry.get(server, end);
                    if (phone != null) {
                        phone.resetCallState();
                    }
                }
                if (server.getBlockEntity(trunk.partner()) instanceof CommsRelayBlockEntity partner) {
                    Trunk theirs = partner.trunks.get(trunk.far());
                    if (theirs != null) {
                        partner.dropTrunk(theirs);
                    }
                }
                dropTrunk(trunk);
                return true;
            }
        }
        return false;
    }

    // --- ping -----------------------------------------------------------------------

    /**
     * Pings the exchange(s) with station ID {@code target}: the answer comes back after
     * {@link #PING_TICKS} ({@link #pingResult}, and a {@code comms_relay_ping} event), as
     * whether the two would trunk now, or the first thing in the way.
     */
    public void ping(int target) {
        pingTarget = clampId(target);
        pingResult = PingResult.PINGING;
        pingMargin = 0;
        pingTicks = PING_TICKS;
        pingRetries = PING_RETRIES;
        changed();
    }

    private void finishPing(ServerLevel server) {
        PingResult result = PingResult.NOT_FOUND;
        double margin = Double.NaN;
        CommsRelayBlockEntity answered = null;
        boolean unsure = false;
        if (pingTarget == NO_ID) {
            result = PingResult.NO_ID;
        } else if (!onAir()) {
            result = radio.available() ? PingResult.OFF : PingResult.NO_ANTENNA;
        } else if (radio.txCount() == 0 || radio.rxCount() == 0) {
            result = PingResult.NO_ANTENNA;
        } else {
            List<CommsRelayBlockEntity> found = CommsRelays.withId(server, pingTarget, this);
            if (found.isEmpty() && pingTarget == stationId) {
                result = PingResult.SELF;
            }
            for (CommsRelayBlockEntity other : found) {
                PingResult r;
                double m = Double.NaN;
                if (!other.onAir()) {
                    r = PingResult.PARTNER_OFF;
                } else if (!bandsMeet(other)) {
                    r = PingResult.NO_BAND;
                } else if (!radio.reaches(server, other.radio)) {
                    r = PingResult.NO_REPLY;
                    unsure |= Double.isNaN(radio.marginFrom(server, other.radio));
                } else if (!admits(other)) {
                    r = PingResult.LOCKED;
                } else if (!other.admits(this)) {
                    r = PingResult.REFUSED;
                } else {
                    r = PingResult.OK;
                    m = Math.min(radio.marginFrom(server, other.radio), other.radio.marginFrom(server, radio));
                }
                if (r.ordinal() < result.ordinal()) {
                    result = r;
                    margin = m;
                    answered = other;
                }
            }
        }
        if (result != PingResult.OK && unsure && pingRetries-- > 0) {
            pingTicks = PING_RETRY_TICKS; // the addon was too busy to measure the path: ask again
            return;
        }
        pingResult = result;
        pingMargin = Double.isNaN(margin) ? 0 : (int) Math.max(0, Math.round(margin));
        ComputerLinkBehaviour.event(this, "comms_relay_ping", pingTarget, result.key(), pingMargin);
        if (answered != null && result.ordinal() <= PingResult.REFUSED.ordinal()) {
            ComputerLinkBehaviour.event(answered, "comms_relay_pinged", stationId);
        }
        changed();
    }

    // --- ticking -------------------------------------------------------------------

    @Override
    public void tick() {
        if (level instanceof ServerLevel server) {
            serverTick(server);
        }
        super.tick();
        if (level != null && level.isClientSide) {
            CommsRelaySoundClient.tick(worldPosition, isOn());
            float freqTarget = knobDegrees(CommsRelayClient.shown(worldPosition, CommsRelayClient.FREQ, channel), RadioTuning.MAX_CHANNEL);
            float levelTarget = knobDegrees(CommsRelayClient.shown(worldPosition, CommsRelayClient.LEVEL, txLevel), RadioTuning.MAX_LEVEL);
            prevFreqKnob = Float.isNaN(freqKnob) ? freqTarget : freqKnob;
            freqKnob = prevFreqKnob + (freqTarget - prevFreqKnob) * KNOB_EASE;
            prevLevelKnob = Float.isNaN(levelKnob) ? levelTarget : levelKnob;
            levelKnob = prevLevelKnob + (levelTarget - prevLevelKnob) * KNOB_EASE;
        }
    }

    private void serverTick(ServerLevel server) {
        if (ceeDevice == null || !ceeDevice.isValid()) {
            ceeDevice = DevicesSavedData.load(server).getDevice(worldPosition, CommsRelayDevice.class);
        }
        voltage = PoleAppliance.volts(server, worldPosition, ceeDevice != null ? Math.abs(ceeDevice.getLastVoltage()) : 0.0, loadWatts(server, 0));
        boolean wasOn = isOn();
        powered = voltage >= POWERED_VOLTS && voltage <= MAX_VOLTS;
        long now = server.getGameTime() + worldPosition.asLong();
        if (!isOn()) {
            for (Leg leg : List.copyOf(legs.values())) {
                drop(leg);
            }
            for (Trunk trunk : List.copyOf(trunks.values())) {
                dropTrunk(trunk);
            }
            dataLinks.closeAll(server, "off");
        } else if (now % CHECK_LEGS_EVERY_TICKS == 0) {
            checkLegs(server);
            dataLinks.check(server);
        }
        if (isOn()) {
            dataLinks.tick(server);
        }
        if (isOn() && now % ADOPT_EVERY_TICKS == 0) {
            adoptCalls(server);
            adoptTrunks(server);
        }
        if (pingTicks > 0 && --pingTicks == 0) {
            finishPing(server);
        }
        if (now % TRUNK_LAMP_EVERY_TICKS == 0) {
            boolean ready = onAir() && CommsRelays.anyTrunkPartner(server, this);
            if (ready != trunkReady) {
                trunkReady = ready;
                notifyUpdate();
            }
        }
        chatter(server);

        int[] channels = isOn() && txLevel > 0
                ? java.util.stream.Stream.concat(
                                java.util.stream.Stream.concat(legs.values().stream().map(Leg::channel), trunks.values().stream().map(Trunk::channel)),
                                dataLinks.links().stream().map(link -> link.channel))
                        .mapToInt(Integer::intValue).toArray()
                : new int[0];
        radio.tick(server, channels);
        broadcastWiredSides(server);
        txAntennas = radio.txCount();
        rxAntennas = radio.rxCount();
        reach = radio.reach(server, txLevel);
        radioAvailable = radio.available();
        if (ceeDevice != null) {
            ceeDevice.setLoadWatts(loadWatts(server, channels.length));
        }

        BlockState state = getBlockState();
        if (state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED) != powered) {
            server.setBlock(worldPosition, state.setValue(BlockStateProperties.POWERED, powered), Block.UPDATE_CLIENTS);
        }
        if (wasOn != isOn() || (server.getGameTime() & 7L) == 0L) {
            notifyUpdate();
        }
    }

    /** The computer chatter: the addon's own timing, from the moment the box is switched on. */
    private void chatter(ServerLevel server) {
        boolean on = isOn();
        if (on != chatterWasOn) {
            chatterWasOn = on;
            chatterTimer = CHATTER_FIRST_TICKS;
        }
        if (!on || --chatterTimer > 0) {
            return;
        }
        chatterTimer = CHATTER_EVERY_TICKS;
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(CHATTER);
        if (sound != null) {
            server.playSound(null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5,
                    sound, SoundSource.BLOCKS, CHATTER_VOLUME, 1f);
        }
    }

    /** Drops the legs whose call ended, moved, or left the band. */
    private void checkLegs(ServerLevel server) {
        for (Leg leg : List.copyOf(legs.values())) {
            boolean alive = server.isLoaded(leg.radio())
                    && server.getBlockEntity(leg.radio()) instanceof RadioTelephoneBlockEntity phone
                    && phone.isBusy() && leg.wired().equals(phone.callPartnerPos()) && inBand(leg.channel());
            if (!alive) {
                drop(leg);
            } else {
                RadioTelephoneBlockEntity phone = (RadioTelephoneBlockEntity) server.getBlockEntity(leg.radio());
                if (phone.callChannel() != leg.channel()) {
                    phone.setCallChannel(leg.channel());
                }
            }
        }
        for (Trunk trunk : List.copyOf(trunks.values())) {
            TelephoneNode local = server.isLoaded(trunk.local()) ? TelephoneRegistry.get(server, trunk.local()) : null;
            boolean alive = local != null && local.isBusy() && trunk.far().equals(local.callPartnerPos())
                    && inBand(trunk.channel()) && server.isLoaded(trunk.partner())
                    && server.getBlockEntity(trunk.partner()) instanceof CommsRelayBlockEntity partner
                    && partner.trunks.containsKey(trunk.far()) && canTrunk(server, partner);
            if (!alive) {
                // The far exchange may be loaded but not ticking: free its end of the trunk too.
                if (server.isLoaded(trunk.partner()) && server.getBlockEntity(trunk.partner()) instanceof CommsRelayBlockEntity partner) {
                    Trunk theirs = partner.trunks.get(trunk.far());
                    if (theirs != null && theirs.channel() == trunk.channel()) {
                        partner.dropTrunk(theirs);
                    }
                }
                dropTrunk(trunk);
            }
        }
        syncLegs();
    }

    /**
     * Trunk calls this exchange joins that no exchange has a channel for: after a
     * world load (trunks aren't saved, the phones' calls are), or a call set up by a phone
     * that doesn't ask first (Iden's). Keeps the channel the far end already has, if any.
     */
    private void adoptTrunks(ServerLevel server) {
        for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
            if (CommsRelays.onAir(node) || !(node instanceof net.minecraft.world.level.block.entity.BlockEntity be)
                    || be.getLevel() != server || !node.isBusy() || trunks.containsKey(node.telephonePos())) {
                continue;
            }
            TelephoneNode partner = TelephoneRegistry.get(server, node.callPartnerPos());
            if (partner == null || CommsRelays.onAir(partner) || CommsRelays.trunkCarried(node)
                    || CommsRelays.trunkCarried(partner)) {
                continue;
            }
            CommsRelays.Trunk pair = CommsRelays.trunk(node, partner);
            if (pair == null || pair.near() != this) {
                continue;
            }
            int free = freeTrunkChannel(server, pair.far(), -1);
            if (free >= 0) {
                carryTrunk(pair.far(), node, partner, free);
                pair.far().carryTrunk(this, partner, node, free);
            }
        }
    }

    /**
     * Calls this exchange joins that no exchange has a channel for: after a world
     * load (legs aren't saved, the phones' calls are), or a call set up by a phone that
     * doesn't ask first. Keeps the phone's channel when it is still free.
     */
    private void adoptCalls(ServerLevel server) {
        for (TelephoneNode node : TelephoneRegistry.serverPhones()) {
            if (!(node instanceof RadioTelephoneBlockEntity phone) || !phone.onAir() || phone.getLevel() != server || !phone.isBusy()
                    || legs.containsKey(phone.getBlockPos())) {
                continue;
            }
            TelephoneNode partner = TelephoneRegistry.get(server, phone.callPartnerPos());
            if (partner == null || CommsRelays.onAir(partner) || phone.canReachByWire(partner)
                    || CommsRelays.carried(phone) || CommsRelays.carrier(phone, partner) != this) {
                continue;
            }
            int free = freeChannel(server, phone, phone.callChannel());
            if (free >= 0) {
                carry(phone, partner, free);
            }
        }
    }

    /** The electronics, 20 W per antenna, and the TX antennas' RF for every channel on the air. */
    private double loadWatts(ServerLevel server, int channelsOnAir) {
        if (!powered) {
            return BASE_WATTS;
        }
        double watts = BASE_WATTS + ANTENNA_WATTS * (radio.txCount() + radio.rxCount());
        return watts + channelsOnAir * radio.rfWatts(server, txLevel);
    }

    private void syncLegs() {
        List<LegInfo> info = new ArrayList<>();
        if (level instanceof ServerLevel server) {
            for (Leg leg : legs.values()) {
                TelephoneNode phone = TelephoneRegistry.get(server, leg.radio());
                TelephoneNode wired = TelephoneRegistry.get(server, leg.wired());
                info.add(new LegInfo(leg.channel(), phone != null ? phone.ownNumber() : "", wired != null ? wired.ownNumber() : "",
                        phone instanceof RadioTelephoneBlockEntity p ? p.telephoneCore().callState() : "idle", -1));
            }
            for (Trunk trunk : trunks.values()) {
                TelephoneNode local = TelephoneRegistry.get(server, trunk.local());
                TelephoneNode far = TelephoneRegistry.get(server, trunk.far());
                int partnerId = server.getBlockEntity(trunk.partner()) instanceof CommsRelayBlockEntity partner ? partner.stationId : NO_ID;
                info.add(new LegInfo(trunk.channel(), far != null ? far.ownNumber() : "", local != null ? local.ownNumber() : "",
                        local == null ? "idle" : local.isCallAnswered() ? "in_call" : "calling", partnerId));
            }
            for (RelayDataLinks.Link link : dataLinks.links()) {
                int partnerId = server.getBlockEntity(link.partner) instanceof CommsRelayBlockEntity partner ? partner.stationId : NO_ID;
                info.add(new LegInfo(link.channel, "", "", DATA_STATE, partnerId));
            }
        }
        info.sort((a, b) -> Integer.compare(a.channel(), b.channel()));
        if (!info.equals(legInfo)) {
            legInfo = List.copyOf(info);
            notifyUpdate();
        }
    }

    /** A knob's angle for {@code value} of {@code max}: the Radio Modem's 270 degree sweep, 135 left of up to 135 right. */
    static float knobDegrees(int value, int max) {
        return -135f + 270f * Math.max(0, Math.min(max, value)) / max;
    }

    /** The knobs' angles between ticks (client), degrees clockwise from straight up. */
    public float freqKnobDegrees(float partialTicks) {
        return Float.isNaN(freqKnob) ? knobDegrees(channel, RadioTuning.MAX_CHANNEL)
                : prevFreqKnob + (freqKnob - prevFreqKnob) * partialTicks;
    }

    public float levelKnobDegrees(float partialTicks) {
        return Float.isNaN(levelKnob) ? knobDegrees(txLevel, RadioTuning.MAX_LEVEL)
                : prevLevelKnob + (levelKnob - prevLevelKnob) * partialTicks;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        CommsRelays.add(this);
    }

    @Override
    public void remove() {
        super.remove();
        if (level instanceof ServerLevel server) {
            dataLinks.closeAll(server, "gone");
        }
        CommsRelays.remove(this);
        endBroadcasts();
        if (level != null && level.isClientSide) {
            CommsRelaySoundClient.forget(worldPosition);
        }
        if (level instanceof ServerLevel server) {
            radio.leaveAir(server);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel server) {
            dataLinks.closeAll(server, "gone");
        }
        CommsRelays.remove(this);
        endBroadcasts();
        if (level != null && level.isClientSide) {
            CommsRelaySoundClient.forget(worldPosition);
        }
    }

    // --- the wired sides of carried calls, on the air ------------------------------

    /** Whether it transmits now: on, a level above 0, a transmitting antenna. */
    boolean transmitting() {
        return isOn() && txLevel > 0 && radio.txCount() > 0;
    }

    /** The wired phones whose side of a call it carries on the air: radio legs and trunks alike. */
    List<WiredSide> wiredSides() {
        List<WiredSide> sides = new ArrayList<>(legs.size() + trunks.size());
        legs.values().forEach(leg -> sides.add(new WiredSide(leg.wired(), leg.channel())));
        trunks.values().forEach(trunk -> sides.add(new WiredSide(trunk.local(), trunk.channel())));
        return sides;
    }

    /**
     * Each carried wired phone's side of its call goes on the network's air ({@link CallOnAir}), as
     * a Radio Telephone's own side does: the addon's receivers and repeaters carry it, under the
     * wired phone's own sender id, on that call's channel.
     */
    private void broadcastWiredSides(ServerLevel server) {
        Map<BlockPos, Integer> channels = new HashMap<>();
        if (transmitting()) {
            wiredSides().forEach(side -> channels.put(side.phone(), side.channel()));
        }
        broadcasts.entrySet().removeIf(entry -> {
            if (channels.containsKey(entry.getKey())) {
                return false;
            }
            entry.getValue().end();
            return true;
        });
        channels.forEach((wired, channel) -> {
            TelephoneNode phone = TelephoneRegistry.get(server, wired);
            CallOnAir call = broadcasts.computeIfAbsent(wired, at -> new CallOnAir(StationIds.of(at),
                    (payload, audio) -> transmit(server, at, payload, audio)));
            call.tick(server, wired, phone == null ? null : AirMessages.cleanName(phone.getLabel()),
                    phone != null && phone.isCallAnswered(), true);
        });
    }

    /** Sends {@code payload} for the wired phone at {@code wired} on its call's channel. */
    private void transmit(ServerLevel server, BlockPos wired, Map<String, Object> payload, boolean audio) {
        AirBackend air = RadioAir.backend();
        if (air == null || !transmitting()) {
            return;
        }
        for (WiredSide side : wiredSides()) {
            if (side.phone().equals(wired)) {
                air.transmit(server, worldPosition, StationIds.of(wired), side.channel(), txLevel, radio.tx(server),
                        radio.reach(server, txLevel), payload, audio);
                return;
            }
        }
    }

    private void endBroadcasts() {
        broadcasts.values().forEach(CallOnAir::end);
        broadcasts.clear();
    }

    // --- ComputerCraft CEE Addon: what its computers find down the data pin's cable ---

    @Override
    public IPeripheral peripheral() {
        return CceeComputerLinks.peripheral(this);
    }

    @Override
    public boolean isPeripheralLive() {
        return CceeComputerLinks.isLive(this);
    }

    @Override
    public String sourceName() {
        return CceeComputerLinks.sourceName(this);
    }

    // --- readout + NBT ----------------------------------------------------------

    @Override
    public boolean addToTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(Lang.component("comms_relay.name")).withStyle(ChatFormatting.WHITE));
        if (!label.isEmpty()) {
            tooltip.add(Component.literal(label).withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
        }
        if (!powered) {
            tooltip.add((voltage > MAX_VOLTS
                    ? Lang.component("comms_relay.overvoltage", Math.round(voltage), Math.round(MAX_VOLTS))
                    : Lang.component("comms_relay.no_power", Math.round(voltage), com.cio.createinteroperable.grid.GridStandard.mainsRangeText())).withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Lang.component(enabled ? "comms_relay.on" : "comms_relay.off")
                    .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        }
        com.cio.createinteroperable.pole.client.PoleFedClient.addLine(level, worldPosition, tooltip);
        tooltip.add(Lang.component("comms_relay.band", channel, lastChannel()).withStyle(ChatFormatting.AQUA));
        if (!radioAvailable) {
            tooltip.add(Lang.component("telephone.radio.unavailable").withStyle(ChatFormatting.RED));
        } else if (txAntennas == 0 || rxAntennas == 0) {
            tooltip.add(Lang.component(txAntennas == 0 ? "telephone.radio.no_tx_antenna" : "telephone.radio.no_rx_antenna")
                    .withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Lang.component("comms_relay.in_use", legInfo.size(), bandWidth)
                .withStyle(legInfo.isEmpty() ? ChatFormatting.GRAY : ChatFormatting.GREEN));
        if (!isPlayerSneaking) {
            TelephoneCore.sneakHint(tooltip);
            return true;
        }
        tooltip.add(Lang.component("telephone.radio.level", txLevel, Math.round(reach)).withStyle(ChatFormatting.GRAY));
        tooltip.add((areaCode == ANY_AREA ? Lang.component("comms_relay.area_any")
                : Lang.component("comms_relay.area", String.format("%03d", areaCode))).withStyle(ChatFormatting.GRAY));
        if (radioAvailable && txAntennas > 0 && rxAntennas > 0) {
            tooltip.add(Lang.component("telephone.radio.antennas", txAntennas, rxAntennas).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add((stationId == NO_ID ? Lang.component("comms_relay.id_none")
                : Lang.component("comms_relay.id", formatId(stationId))).withStyle(ChatFormatting.GRAY));
        if (lockId != NO_ID) {
            tooltip.add(Lang.component("comms_relay.locked", formatId(lockId)).withStyle(ChatFormatting.GOLD));
        }
        if (keepLoaded) {
            tooltip.add(Lang.component(RadioChunkLoading.allowed() ? "telephone.radio.keeps_loaded"
                    : "telephone.radio.keeps_loaded_disabled").withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Lang.component(trunkReady ? "comms_relay.trunk_ready" : "comms_relay.trunk_none")
                .withStyle(trunkReady ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        for (LegInfo leg : legInfo) {
            tooltip.add((leg.isData()
                    ? Lang.component("comms_relay.data_leg", leg.channel(), formatId(leg.trunkId()))
                    : leg.isTrunk()
                    ? Lang.component("comms_relay.trunk_leg", leg.channel(), leg.wiredNumber(), leg.radioNumber(), formatId(leg.trunkId()))
                    : Lang.component("comms_relay.leg", leg.channel(), leg.radioNumber(), leg.wiredNumber()))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        return true;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        label = tag.getString("Label");
        channel = RadioTuning.clampChannel(tag.getInt("RadioChannel"));
        txLevel = tag.contains("RadioLevel") ? RadioTuning.clampLevel(tag.getInt("RadioLevel")) : RadioTuning.DEFAULT_LEVEL;
        bandWidth = RadioTuning.clampWidth(channel, tag.contains("RadioWidth") ? tag.getInt("RadioWidth") : 4);
        areaCode = tag.contains("AreaCode") ? Math.min(MAX_AREA, tag.getInt("AreaCode")) : ANY_AREA;
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        stationId = clampId(tag.getInt("StationId"));
        lockId = clampId(tag.getInt("LockId"));
        keepLoaded = tag.getBoolean("KeepChunkLoaded");
        pingTarget = clampId(tag.getInt("PingTarget"));
        if (clientPacket) {
            pingResult = PingResult.NONE;
            for (PingResult r : PingResult.values()) {
                if (r.name().equals(tag.getString("Ping"))) {
                    pingResult = r;
                }
            }
            pingMargin = tag.getInt("PingMargin");
            trunkReady = tag.getBoolean("TrunkReady");
            powered = tag.getBoolean("Powered");
            voltage = tag.getDouble("Voltage");
            txAntennas = tag.getInt("RadioTx");
            rxAntennas = tag.getInt("RadioRx");
            reach = tag.getDouble("RadioReach");
            radioAvailable = !tag.getBoolean("RadioBroken");
            List<LegInfo> info = new ArrayList<>();
            for (Tag t : tag.getList("Legs", Tag.TAG_COMPOUND)) {
                CompoundTag leg = (CompoundTag) t;
                info.add(new LegInfo(leg.getInt("Channel"), leg.getString("Radio"), leg.getString("Wired"), leg.getString("State"),
                        leg.contains("Trunk") ? leg.getInt("Trunk") : -1));
            }
            legInfo = List.copyOf(info);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putString("Label", label);
        tag.putInt("RadioChannel", channel);
        tag.putInt("RadioLevel", txLevel);
        tag.putInt("RadioWidth", bandWidth);
        tag.putInt("AreaCode", areaCode);
        tag.putBoolean("Enabled", enabled);
        tag.putInt("StationId", stationId);
        tag.putInt("LockId", lockId);
        tag.putBoolean("KeepChunkLoaded", keepLoaded);
        tag.putInt("PingTarget", pingTarget);
        if (clientPacket) {
            tag.putString("Ping", pingResult.name());
            tag.putInt("PingMargin", pingMargin);
            tag.putBoolean("TrunkReady", trunkReady);
            tag.putBoolean("Powered", powered);
            tag.putDouble("Voltage", voltage);
            tag.putInt("RadioTx", txAntennas);
            tag.putInt("RadioRx", rxAntennas);
            tag.putDouble("RadioReach", reach);
            tag.putBoolean("RadioBroken", !radioAvailable);
            ListTag list = new ListTag();
            for (LegInfo info : legInfo) {
                CompoundTag leg = new CompoundTag();
                leg.putInt("Channel", info.channel());
                leg.putString("Radio", info.radioNumber());
                leg.putString("Wired", info.wiredNumber());
                leg.putString("State", info.state());
                if (info.trunkId() >= 0) {
                    leg.putInt("Trunk", info.trunkId());
                }
                list.add(leg);
            }
            tag.put("Legs", list);
        }
    }
}
