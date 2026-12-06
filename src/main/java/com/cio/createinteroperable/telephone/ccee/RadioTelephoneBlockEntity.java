package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.pole.PoleAppliance;
import com.cio.createinteroperable.radio.AirBackend;
import com.cio.createinteroperable.radio.RadioAir;
import com.cio.createinteroperable.radio.message.AirMessages;
import com.cio.createinteroperable.radio.station.RadioLinks;
import com.cio.createinteroperable.radio.station.RadioStation;
import com.cio.createinteroperable.CIOValueBox;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.computer.ccee.CceeComputerLinks;
import com.cio.createinteroperable.telephone.CioTelephone;
import com.cio.createinteroperable.telephone.RadioRouting;
import com.cio.createinteroperable.telephone.RadioTuning;
import com.cio.createinteroperable.telephone.TelephoneAutoAnswerBehaviour;
import com.cio.createinteroperable.telephone.TelephoneCore;
import com.cio.createinteroperable.telephone.TelephoneNode;
import com.cio.createinteroperable.telephone.TelephoneRegistry;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.cio.createinteroperable.telephone.cee.TelephoneDevice;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.newclear.ccceaddon.lua.CEEPeripheralSource;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import com.cio.createinteroperable.telephone.ccee.client.RadioKnobClient;

/**
 * The Radio Telephone: a CEE telephone that also calls over the ComputerCraft CEE
 * Addon's radio. Its TX pin is cabled (Peripheral Cable) to TX antennas or dishes and
 * its RX pin to RX antennas or dishes; another radio phone on the same channel that
 * the antennas reach both ways can then be dialled by its number, rings, and the call
 * carries everything a wired call does (voice, call outputs, redstone, computer events).
 * Reachability is the only difference, so the call itself is {@link TelephoneCore}'s.
 *
 * <p>On the addon's air (see {@link RadioLinks}): while transmitting the phone is in the
 * addon's transmitter registry like a live modem. A new radio call is refused with a busy
 * tone when another transmitter already reaches either phone on the channel (listen
 * before talk). During a call, a weaker signal and other transmitters on the channel add
 * line noise; one the call can't out-shout (FM capture: the wanted signal at least
 * {@link #CAPTURE_RATIO} times the interferer's margin) breaks it up, and after
 * {@link #GARBLE_DROP_TICKS} the call drops.</p>
 *
 * <p>It is also a TeleLink station ({@link TeleLinkPhone}): computers running Telecontrol or
 * Radiotronic on a modem it reaches can call it and be called, and a number no radio
 * phone in reach has is dialled on the air for such a computer (an exchange) to carry.</p>
 *
 * <p>Bands: the phone is tuned to a band ({@link RadioTuning}: a start channel and a width).
 * Idle, it listens on the band's first channel, the paging channel. A direct call to
 * another radio phone on the same band takes the highest channel in the band that is clear
 * at both phones; a call through an exchange takes the channel the exchange names
 * (TeleLink's {@code ch}), exchanges handing out channels from the bottom of the band.
 * The call stays there until it ends ({@link #activeChannel}).</p>
 *
 * <p>Takes any supply from 12 V to 240 V ({@link TelephoneCore.Rating#WIDE_12_240V}) as
 * a constant-power load ({@link #loadWatts}). The data pin (node 2) is a CIO phone's
 * usual tap: a Peripheral Cable makes the phone a {@code cio_telephone} peripheral with
 * the radio methods, a CEE wire carries wired calls to other phones' taps.</p>
 *
 * <p>Route ({@link Route}): {@code DIRECT}, its own antennas as above; {@code RTI}, the
 * antennas quiet and the phone a wired phone of a Radio Telephone Exchange its wire reaches
 * (the nearest, or the one {@link #rtiLock} names), which carries its radio calls and its
 * trunk calls; {@code OFF}, wire calls only. {@link #pingRti} finds the nearest reachable one.</p>
 */
public class RadioTelephoneBlockEntity extends SmartBlockEntity
        implements IHaveHoveringInformation, CioTelephone, CEEPeripheralSource, RadioStation, RadioRouting {
    /** What the phone itself draws: its electronics and the lit visor. */
    static final double PHONE_WATTS = 6.0;
    /** Per antenna on its pins, as the Radio Modem charges. */
    static final double ANTENNA_WATTS = 20.0;
    /** The pointer eases toward the tuned channel, this fraction of the way per tick. */
    private static final float POINTER_EASE = 0.35f;
    /** How often reception (signal, interference) is re-measured during a call. */
    private static final int RECEPTION_EVERY_TICKS = 20;
    /** How often RX antennas that hear something are reported to Radio Goggles. */
    private static final int RX_GLOW_EVERY_TICKS = 10;
    /** The wanted signal's margin must be this many times an interferer's to stay clear. */
    static final double CAPTURE_RATIO = 1.5;
    /** A call broken up this long drops. */
    static final int GARBLE_DROP_TICKS = 60;

    private final TelephoneCore core = new TelephoneCore(this, TelephoneCore.Rating.GRID);
    private final RadioLinks radio = new RadioLinks(this);
    private final TeleLinkPhone teleLink = new TeleLinkPhone(this);
    private final CallOnAir callOnAir = new CallOnAir(teleLink.stationId(), (payload, audio) -> PhoneAir.send(this, payload, audio));
    @Nullable
    private RadioTelephoneDevice ceeDevice;
    private TelephoneAutoAnswerBehaviour autoAnswerValue;

    /** The band's first channel (the paging channel) and its width. */
    private int channel = RadioTuning.MIN_CHANNEL;
    private int bandWidth = 1;
    private int txLevel = RadioTuning.DEFAULT_LEVEL;
    /** The channel the current call moved to, or -1: idle phones are on the paging channel. */
    private int callChannel = -1;

    /** Synced for the readout. */
    private int txAntennas;
    private int rxAntennas;
    private double reach;
    private boolean radioAvailable = true;
    /** Reception on a radio call: 0-3 bars, another transmitter heard, the call breaking up. */
    private int signalBars;
    private boolean interference;
    private boolean breakingUp;
    /** Something else is on the channel it is on (a station, another call): idle, the visor says "Noise". */
    private boolean airNoise;
    /** Server: ticks the call has been broken up; the margin the partner arrives with. */
    private int garbledTicks;
    private double signalMargin = -1;
    private float noiseFactor = 1f;
    /** Why the radio last failed, in the addon's style ("channel_busy", "interference", "no_signal"), or null. */
    @Nullable
    private String lastError;

    /** Keeps its chunk loaded and ticking (see {@link RadioChunkLoading}). */
    private boolean keepLoaded;

    /** How its calls leave it: its own antennas, an exchange on its wire, or the wire alone. */
    public enum Route {
        DIRECT, RTI, OFF;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Route of(int ordinal) {
            Route[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : DIRECT;
        }
    }

    /** How often (RTI route) it re-chooses its exchange, and how long a ping's answer shows. */
    private static final int RTI_CHOOSE_EVERY_TICKS = 20;
    public static final int PING_SHOW_TICKS = 200;

    private Route route = Route.DIRECT;
    /** The exchange ID it is locked to on the RTI route, or {@link CommsRelayBlockEntity#NO_ID} for the nearest. */
    private int rtiLock = CommsRelayBlockEntity.NO_ID;
    /** Server: the exchange it uses now (RTI route), or null. */
    @Nullable
    private BlockPos rtiPos;
    /** Synced: that exchange as the screen shows it - found, its ID, label, switched on. */
    private boolean rtiFound;
    private int rtiId;
    private String rtiLabel = "";
    private boolean rtiOn;
    /** Synced: the last ping - when, whether one answered, its ID and how far (blocks). */
    private long pingTime = Long.MIN_VALUE;
    private boolean pingFound;
    private int pingId;
    private int pingBlocks;

    /** Client: the frequency pointer's angle, eased. */
    private float pointerDegrees = Float.NaN;
    private float prevPointerDegrees;

    public RadioTelephoneBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        // On the auto_lever, east side [10.5,4,14]-[11.5,7,15].
        autoAnswerValue = new TelephoneAutoAnswerBehaviour(this, slot(11.55, 5.5, 14.5, 270));
        behaviours.add(autoAnswerValue);
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    private static CIOValueBox slot(double x, double y, double z, int baseAngle) {
        return new CIOValueBox(x, y, z, CIOValueBox.faceForBaseAngle(baseAngle), 5 / 16f,
                (state, v) -> CeeTelephoneBlock.rotateY(v, CeeTelephoneBlock.angleFor(state))).fromAnySide();
    }

    // --- CioTelephone -------------------------------------------------------

    @Override
    public TelephoneCore telephoneCore() {
        return core;
    }

    @Override
    public TelephoneAutoAnswerBehaviour autoAnswerBehaviour() {
        return autoAnswerValue;
    }

    @Override
    public Component telephoneName() {
        return Lang.component("telephone.name.radio");
    }

    @Override
    public String kindId() {
        return "radio";
    }

    @Override
    public Component wiringLabel() {
        return Lang.component("telephone.wiring.radio");
    }

    @Override
    public void playRingSound() {
        AllSoundEvents.DESK_BELL_USE.play(level, null, worldPosition);
    }

    @Override
    public Object pgTapNetwork() {
        return null;
    }

    @Override
    public boolean ceeTapReaches(BlockPos otherPos) {
        return level instanceof ServerLevel serverLevel && TelephoneDevice.tapReaches(serverLevel, worldPosition, otherPos);
    }

    /**
     * A wired call on the data pin, as any CIO phone, a radio path to another radio phone, or
     * (through {@link com.cio.createinteroperable.telephone.TelephoneBridges}) a radio path to a
     * Radio Telephone Exchange whose tap reaches a wired phone.
     */
    @Override
    public boolean canReach(TelephoneNode other) {
        if (CioTelephone.super.canReach(other)) {
            return true;
        }
        return onAir() && other instanceof RadioTelephoneBlockEntity far && far.onAir() && radioReaches(far);
    }

    /**
     * Listen before talk: a radio call (not one the data pin's wire carries) needs a channel
     * in the band that is clear at both phones. Both phones move to the highest one; with
     * none clear, the call is refused. A call to a wired phone through an exchange takes
     * a free channel of the exchange's band instead ({@link CommsRelayBlockEntity#claim}).
     */
    @Override
    public boolean channelBusyFor(TelephoneNode target) {
        if (!(level instanceof ServerLevel server) || canReachByWire(target) || !onAir()) {
            return false; // off the air it is a wired phone: the far end's check claims any channel
        }
        if (!(target instanceof RadioTelephoneBlockEntity far) || !far.onAir()) {
            return relayBusy(target);
        }
        int free = freeChannel(server, far);
        if (free < 0) {
            setLastError("channel_busy");
            return true;
        }
        setCallChannel(free);
        far.setCallChannel(free);
        return false;
    }

    /**
     * The highest channel in the band that no other transmitter reaches either phone on
     * (the paging channel itself only for a one-channel band), or -1. From the top down:
     * exchanges hand out their lines from the bottom up, so the two rarely meet.
     */
    private int freeChannel(ServerLevel server, RadioTelephoneBlockEntity far) {
        Set<BlockPos> ours = Set.of(worldPosition, far.worldPosition);
        int lowest = bandWidth > 1 ? channel + 1 : channel;
        for (int ch = channel + bandWidth - 1; ch >= lowest; ch--) {
            if (radio.interference(server, ch, ours) <= 0 && far.radio.interference(server, ch, ours) <= 0) {
                return ch;
            }
        }
        return -1;
    }

    /** A wired phone calls this one through an exchange: the same channel hunt, from the other end. */
    @Override
    public boolean channelBusyForIncoming(TelephoneNode caller) {
        if (!onAir()) {
            return CioTelephone.super.channelBusyForIncoming(caller); // as a wired phone
        }
        return level instanceof ServerLevel && !CommsRelays.onAir(caller) && !canReachByWire(caller)
                && relayBusy(caller);
    }

    /** True (and why) when the exchange joining this phone to the wired phone {@code wired} has no channel free. */
    private boolean relayBusy(TelephoneNode wired) {
        CommsRelayBlockEntity relay = CommsRelays.carrier(this, wired);
        if (relay == null) {
            return false; // not a relayed call: TelephoneCore decides
        }
        if (!relay.claim(this, wired)) {
            setLastError("channel_busy");
            return true;
        }
        return false;
    }

    private boolean radioReaches(RadioTelephoneBlockEntity far) {
        return level instanceof ServerLevel serverLevel && far.getLevel() == level && far != this
                && isPowered() && far.isPowered()
                && channel == far.channel && bandWidth == far.bandWidth && txLevel > 0 && far.txLevel > 0
                && radio.reaches(serverLevel, far.radio);
    }

    // --- route ----------------------------------------------------------------

    public Route route() {
        return route;
    }

    /** On its own antennas (the DIRECT route): only then does it transmit, hear or reach radio phones itself. */
    public boolean onAir() {
        return route == Route.DIRECT;
    }

    @Override
    public int rtiLock() {
        return rtiLock;
    }

    /** Sets the route and the exchange lock ({@link CommsRelayBlockEntity#NO_ID}: the nearest). */
    public void setRoute(Route route, int lock) {
        Route was = this.route;
        this.route = route;
        rtiLock = CommsRelayBlockEntity.clampId(lock);
        if (level instanceof ServerLevel server) {
            if (was == Route.DIRECT && route != Route.DIRECT) {
                radio.leaveAir(server);
            }
            chooseRti(server);
        }
        setChanged();
        notifyUpdate();
    }

    /** Server: the exchange it uses on the RTI route (null on another route, or none reachable). */
    @Nullable
    BlockPos rtiPos() {
        return route == Route.RTI ? rtiPos : null;
    }

    public boolean rtiFound() {
        return rtiFound;
    }

    public int rtiId() {
        return rtiId;
    }

    public String rtiLabel() {
        return rtiLabel;
    }

    public boolean rtiOn() {
        return rtiOn;
    }

    /** Whether a ping's answer is still showing (client: as synced). */
    public boolean pingShowing() {
        return level != null && level.getGameTime() >= pingTime && level.getGameTime() - pingTime < PING_SHOW_TICKS;
    }

    public boolean pingFound() {
        return pingFound;
    }

    public int pingId() {
        return pingId;
    }

    public int pingBlocks() {
        return pingBlocks;
    }

    // RadioRouting: what its screen sets and shows.

    @Override
    public int routeIndex() {
        return route.ordinal();
    }

    @Override
    public void setRouting(int route, int lock) {
        setRoute(Route.of(route), lock);
    }

    @Override
    public int pingedId() {
        return pingFound ? pingId : NO_LOCK;
    }

    @Override
    public Component routingReadout() {
        if (pingShowing()) {
            return pingFound ? Lang.component("telephone.screen.rti.nearest", CommsRelayBlockEntity.formatId(pingId), pingBlocks)
                    : Lang.component("telephone.screen.rti.none");
        }
        return switch (route) {
            case DIRECT -> Lang.component("telephone.screen.rti.direct");
            case OFF -> Lang.component("telephone.screen.rti.off");
            case RTI -> !rtiFound
                    ? (rtiLock != NO_LOCK ? Lang.component("telephone.screen.rti.missing", CommsRelayBlockEntity.formatId(rtiLock))
                    : Lang.component("telephone.screen.rti.none"))
                    : Lang.component(rtiOn ? "telephone.screen.rti.using_on" : "telephone.screen.rti.using_off",
                    CommsRelayBlockEntity.formatId(rtiId), rtiLabel);
        };
    }

    /** Finds the nearest exchange its wire reaches (whatever the route), for the screen's LCD. */
    @Override
    public void pingRti() {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        CommsRelayBlockEntity nearest = CommsRelays.nearestOnWire(server, this, CommsRelayBlockEntity.NO_ID);
        pingTime = server.getGameTime();
        pingFound = nearest != null;
        pingId = nearest != null ? nearest.stationId() : CommsRelayBlockEntity.NO_ID;
        pingBlocks = nearest != null ? (int) Math.round(Math.sqrt(nearest.getBlockPos().distSqr(worldPosition))) : 0;
        setChanged();
        notifyUpdate();
    }

    /** The RTI route's exchange: the locked one if the wire reaches it, else the nearest; the LCD's view of it. */
    private void chooseRti(ServerLevel server) {
        CommsRelayBlockEntity relay = route == Route.RTI ? CommsRelays.nearestOnWire(server, this, rtiLock) : null;
        rtiPos = relay != null ? relay.getBlockPos().immutable() : null;
        boolean found = relay != null;
        int id = found ? relay.stationId() : CommsRelayBlockEntity.NO_ID;
        String label = found ? relay.label() : "";
        boolean on = found && relay.isOn();
        if (found != rtiFound || id != rtiId || !label.equals(rtiLabel) || on != rtiOn) {
            rtiFound = found;
            rtiId = id;
            rtiLabel = label;
            rtiOn = on;
            notifyUpdate();
        }
    }

    // --- radio --------------------------------------------------------------

    @Override
    public RadioTuning radioTuning() {
        return new RadioTuning(channel, txLevel, bandWidth);
    }

    @Override
    public void setRadioTuning(RadioTuning tuning) {
        channel = tuning.channel();
        txLevel = tuning.level();
        bandWidth = tuning.width();
        setChanged();
        notifyUpdate();
    }

    @Override
    public boolean keepsChunkLoaded() {
        return keepLoaded;
    }

    @Override
    public void setKeepChunkLoaded(boolean keep) {
        if (keep == keepLoaded) {
            return;
        }
        keepLoaded = keep;
        if (level instanceof ServerLevel server && RadioChunkLoading.allowed()) {
            RadioChunkLoading.hold(server, worldPosition, keep);
        }
        setChanged();
        notifyUpdate();
    }

    /** Takes the chunk ticket back on load (it is saved with the world; holding it again is harmless). */
    @Override
    public void initialize() {
        super.initialize();
        if (keepLoaded && level instanceof ServerLevel server && RadioChunkLoading.allowed()) {
            RadioChunkLoading.hold(server, worldPosition, true);
        }
    }

    /** The band's first channel: the paging channel. */
    public int channel() {
        return channel;
    }

    public int bandWidth() {
        return bandWidth;
    }

    /** The channel the phone is on now: its call's, or the paging channel when idle. */
    public int activeChannel() {
        return callChannel >= 0 ? callChannel : channel;
    }

    /** The current call's channel, or -1 when idle (on the paging channel). */
    public int callChannel() {
        return callChannel;
    }

    /** Moves the current call to {@code ch} (a direct call's free channel, or an exchange's line). */
    void setCallChannel(int ch) {
        int next = ch < 0 ? -1 : RadioTuning.clampChannel(ch);
        if (next != callChannel) {
            callChannel = next;
            setChanged();
            notifyUpdate();
        }
    }

    @Override
    public int txLevel() {
        return txLevel;
    }

    /** Antennas found on the TX / RX pins, the TX reach in blocks (before path loss), and whether the addon's radio is usable. */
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

    @Override
    public RadioLinks radioLinks() {
        return radio;
    }

    @Override
    public int txNode() {
        return RadioTelephoneDevice.TX;
    }

    @Override
    public int rxNode() {
        return RadioTelephoneDevice.RX;
    }

    @Override
    public boolean transmitsOn(int channel) {
        return activeChannel() == channel;
    }

    TeleLinkPhone teleLink() {
        return teleLink;
    }

    /** This phone's TeleLink station id: the {@code from} computers see in {@code cee_radio_message}. */
    public int stationId() {
        return teleLink.stationId();
    }

    /** Powered with an RX antenna: hears the air. */
    boolean canHearRadio() {
        return onAir() && isPowered() && radio.available() && radio.rxCount() > 0;
    }

    /** Powered with a TX antenna and a level above 0: can go on the air. */
    boolean canTransmitRadio() {
        return onAir() && isPowered() && radio.available() && radio.txCount() > 0 && txLevel > 0;
    }

    @Override
    public void onCallEvent(String name, Object... args) {
        teleLink.onCallEvent(name, args);
    }

    @Nullable
    @Override
    public BlockPos voicePartnerPos() {
        return teleLink.voicePartner();
    }

    /** 0-3 bars on a radio call, 0 otherwise. */
    public int signalBars() {
        return signalBars;
    }

    /** Blocks of margin the far phone's signal arrives with on a radio call; -1 otherwise. */
    public double signalMargin() {
        return signalMargin;
    }

    public boolean hasInterference() {
        return interference;
    }

    public boolean isBreakingUp() {
        return breakingUp;
    }

    /** Whether it hears something else on its channel (see {@link RadioPhones}). */
    public boolean hearsAir() {
        return airNoise;
    }

    void setAirNoise(boolean noise) {
        if (noise != airNoise) {
            airNoise = noise;
            notifyUpdate();
        }
    }

    /** This phone and the far end of its call: what it must not hear as a stranger on its channel. */
    Set<BlockPos> ownCall() {
        Set<BlockPos> own = new java.util.HashSet<>();
        own.add(worldPosition);
        BlockPos partner = callPartnerPos();
        if (partner != null) {
            own.add(partner);
        }
        BlockPos voice = voicePartnerPos();
        if (voice != null) {
            own.add(voice);
        }
        return own;
    }

    @Nullable
    public String lastError() {
        return lastError;
    }

    void setLastError(@Nullable String error) {
        lastError = error;
    }

    @Override
    public float lineNoiseFactor() {
        return noiseFactor;
    }

    /** True while the radio is on the air: from dialling (or ringing) until the call ends. */
    public boolean isTransmitting() {
        return onAir() && isPowered() && isBusy() && txAntennas > 0 && txLevel > 0;
    }

    /** The supply load: the phone, 20 W per antenna, and the TX antennas' RF while transmitting. */
    private double loadWatts(ServerLevel server) {
        if (!isPowered()) {
            return PHONE_WATTS;
        }
        double watts = PHONE_WATTS + ANTENNA_WATTS * (radio.txCount() + radio.rxCount());
        return isTransmitting() ? watts + radio.rfWatts(server, txLevel) : watts;
    }

    // --- ticking --------------------------------------------------------------

    @Override
    public void tick() {
        if (level != null && !level.isClientSide) {
            serverTick((ServerLevel) level);
        }
        super.tick();
        if (level != null && level.isClientSide) {
            core.clientTick();
            // While a player turns the dial, it shows their value ahead of the server's.
            int shown = RadioKnobClient.isTurning(worldPosition) ? RadioKnobClient.shown(worldPosition, channel) : activeChannel();
            float target = RadioTuning.dialDegrees(shown);
            prevPointerDegrees = Float.isNaN(pointerDegrees) ? target : pointerDegrees;
            pointerDegrees = prevPointerDegrees + (target - prevPointerDegrees) * POINTER_EASE;
        }
    }

    private void serverTick(ServerLevel server) {
        if (core.isExploded()) {
            return;
        }
        core.advancePulse();
        if (ceeDevice == null || !ceeDevice.isValid()) {
            ceeDevice = DevicesSavedData.load(server).getDevice(worldPosition, RadioTelephoneDevice.class);
        }
        if (ceeDevice != null) {
            ceeDevice.setAnswered(core.callOutputsClosed());
        }
        core.serverTick(PoleAppliance.volts(server, worldPosition, ceeDevice != null ? Math.abs(ceeDevice.getLastVoltage()) : 0.0, loadWatts(server)));
        if (core.isExploded()) {
            return;
        }

        radio.tick(server, isTransmitting(), activeChannel());
        if ((server.getGameTime() + worldPosition.asLong()) % RTI_CHOOSE_EVERY_TICKS == 0) {
            chooseRti(server);
        }
        teleLink.tick(server, canTransmitRadio() && canHearRadio());
        // A radio call (not one over the data pin's wire) goes on the network's air: voices as its own
        // audio (unless TeleLink audio carries them), and the sounds around the phone.
        callOnAir.tick(server, worldPosition, AirMessages.cleanName(getLabel()),
                isCallAnswered() && canTransmitRadio() && radioPartner() != null, !teleLink.carriesAudio(server));
        if (!isBusy()) {
            clearReception();
            setCallChannel(-1); // back to the paging channel
        } else if ((server.getGameTime() + worldPosition.asLong()) % RECEPTION_EVERY_TICKS == 0) {
            measureReception(server);
            if (garbledTicks >= GARBLE_DROP_TICKS) {
                setLastError("interference");
                core.computerHangUp(); // hangs up both ends
                clearReception();
            }
        }
        txAntennas = radio.txCount();
        rxAntennas = radio.rxCount();
        if ((server.getGameTime() + worldPosition.asLong()) % RX_GLOW_EVERY_TICKS == 0 && (signalBars > 0 || airNoise)) {
            // Radio Goggles: its RX antennas are catching the far phone, or something else on its channel.
            AirBackend air = RadioAir.backend();
            if (air != null) {
                air.antennasReceiving(server, radio.rxAntennas());
            }
        }
        reach = radio.reach(server, txLevel);
        radioAvailable = radio.available();
        if (ceeDevice != null) {
            ceeDevice.setLoadWatts(loadWatts(server));
        }

        BlockState state = getBlockState();
        if (state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED) != isPowered()) {
            server.setBlock(worldPosition, state.setValue(BlockStateProperties.POWERED, isPowered()), Block.UPDATE_CLIENTS);
        }

        if ((server.getGameTime() & 7L) == 0L) {
            notifyUpdate();
        }
    }

    /**
     * The far end of this call's radio path: the far phone when the call goes over the radio
     * (not the data pin's wire), or the exchange carrying a call to a wired phone; null
     * for a wired call.
     */
    @Nullable
    private RadioStation radioPartner() {
        TelephoneNode partner = core.partner();
        if (partner == null || canReachByWire(partner) || !onAir()) {
            return null;
        }
        if (partner instanceof RadioTelephoneBlockEntity far && far.onAir()) {
            return far;
        }
        return CommsRelays.carrier(this, partner);
    }

    /** Signal strength, interference and the noise they add, for the call in progress. */
    private void measureReception(ServerLevel server) {
        RadioStation far = radioPartner();
        if (far == null) {
            clearReception();
            return;
        }
        double wanted = radio.marginFrom(server, far.radioLinks());
        if (Double.isNaN(wanted)) {
            return; // not measured yet
        }
        signalMargin = wanted;
        double farReach = far.radioLinks().reach(server, far.txLevel());
        double quality = wanted <= 0 || farReach <= 0 ? 0 : Math.min(1, wanted / farReach);
        signalBars = wanted < 0 ? 0 : quality >= 0.5 ? 3 : quality >= 0.25 ? 2 : 1;
        if (wanted < 0) {
            setLastError("no_signal");
        }

        double other = radio.interference(server, activeChannel(), Set.of(worldPosition, far.getBlockPos()));
        interference = other > 0;
        if (interference && wanted < CAPTURE_RATIO * other) {
            garbledTicks += RECEPTION_EVERY_TICKS;
        } else {
            garbledTicks = 0;
        }
        breakingUp = garbledTicks > 0;
        noiseFactor = 1f + 3f * (float) (1 - quality) + (interference ? 2f : 0f) + (breakingUp ? 4f : 0f);
        if (!interference && wanted >= 0 && isCallAnswered()) {
            setLastError(null);
        }
    }

    private void clearReception() {
        signalBars = 0;
        signalMargin = -1;
        interference = false;
        breakingUp = false;
        garbledTicks = 0;
        noiseFactor = 1f;
    }

    /** The frequency pointer's angle, degrees clockwise from straight up, between ticks. */
    public float pointerDegrees(float partialTicks) {
        if (Float.isNaN(pointerDegrees)) {
            return RadioTuning.dialDegrees(activeChannel());
        }
        return prevPointerDegrees + (pointerDegrees - prevPointerDegrees) * partialTicks;
    }

    boolean isDialingOwnNumber() {
        return core.isDialingOwnNumber();
    }

    boolean isDialingBusyNumber() {
        return core.isDialingBusyNumber();
    }

    InteractionResult onFrontUsed(Player player) {
        return core.onFrontUsed(player);
    }

    InteractionResult onSettingsUsed(Player player) {
        return core.onBackPlateUsed(player);
    }

    InteractionResult onHandsetUsed(Player player) {
        return core.onHandsetUsed(player);
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        TelephoneRegistry.add(this);
    }

    /** Unloaded: its broadcast ends (the call can't go on the air from an unloaded phone). */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        callOnAir.end();
    }

    @Override
    public void remove() {
        super.remove();
        TelephoneRegistry.remove(this);
        callOnAir.end();
        if (level instanceof ServerLevel server) {
            radio.leaveAir(server);
        }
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
        core.addToTooltipBody(tooltip, isPlayerSneaking);
        com.cio.createinteroperable.pole.client.PoleFedClient.addLine(level, worldPosition, tooltip);
        tooltip.add((bandWidth > 1 ? Lang.component("telephone.radio.band", channel, channel + bandWidth - 1)
                : Lang.component("telephone.radio.channel", channel)).withStyle(ChatFormatting.AQUA));
        if (callChannel >= 0 && bandWidth > 1) {
            tooltip.add(Lang.component("telephone.radio.call_channel", callChannel).withStyle(ChatFormatting.AQUA));
        }
        boolean details = isPlayerSneaking;
        if (details) {
            tooltip.add(Lang.component("telephone.radio.level", txLevel, Math.round(reach)).withStyle(ChatFormatting.GRAY));
        }
        if (!radioAvailable) {
            tooltip.add(Lang.component("telephone.radio.unavailable").withStyle(ChatFormatting.RED));
        } else if (txAntennas == 0 || rxAntennas == 0) {
            tooltip.add(Lang.component(txAntennas == 0 ? "telephone.radio.no_tx_antenna" : "telephone.radio.no_rx_antenna")
                    .withStyle(ChatFormatting.GOLD));
        } else if (details) {
            tooltip.add(Lang.component("telephone.radio.antennas", txAntennas, rxAntennas).withStyle(ChatFormatting.GRAY));
        }
        if (isTransmitting()) {
            tooltip.add(Lang.component("telephone.radio.on_air").withStyle(ChatFormatting.GREEN));
        }
        if (isCallAnswered() && signalMargin >= 0) {
            tooltip.add(Lang.component("telephone.radio.signal", bars(signalBars), Math.round(signalMargin))
                    .withStyle(signalBars >= 2 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        if (breakingUp) {
            tooltip.add(Lang.component("telephone.radio.breaking_up").withStyle(ChatFormatting.RED));
        } else if (interference) {
            tooltip.add(Lang.component("telephone.radio.interference").withStyle(ChatFormatting.GOLD));
        } else if (airNoise && !isBusy() && details) {
            tooltip.add(Lang.component("telephone.radio.noise").withStyle(ChatFormatting.YELLOW));
        }
        if (lastError != null && !isBusy()) {
            tooltip.add(errorLine(lastError).withStyle(ChatFormatting.RED));
        }
        if (!details) {
            TelephoneCore.sneakHint(tooltip);
            return true;
        }
        if (keepLoaded) {
            tooltip.add(Lang.component(RadioChunkLoading.allowed() ? "telephone.radio.keeps_loaded"
                    : "telephone.radio.keeps_loaded_disabled").withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Lang.component("telephone.radio.route." + route.key()).withStyle(ChatFormatting.GRAY));
        if (route == Route.RTI) {
            tooltip.add((rtiFound ? Lang.component(rtiOn ? "telephone.radio.rti_on" : "telephone.radio.rti_off",
                    CommsRelayBlockEntity.formatId(rtiId), rtiLabel)
                    : Lang.component("telephone.radio.rti_none")).withStyle(rtiFound && rtiOn ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        }
        return true;
    }

    /** Why the last radio call failed, in words; an error this version has no words for reads as a dropped call. */
    private MutableComponent errorLine(String error) {
        return switch (error) {
            case "channel_busy" -> Lang.component("telephone.radio.error.channel_busy", channel);
            case "interference" -> Lang.component("telephone.radio.error.interference");
            case "no_signal" -> Lang.component("telephone.radio.error.no_signal");
            case "busy" -> Lang.component("telephone.radio.error.busy");
            case "not_found" -> Lang.component("telephone.radio.error.not_found");
            default -> Lang.component("telephone.radio.error.dropped");
        };
    }

    private static String bars(int bars) {
        return "\u2588".repeat(bars) + "\u2591".repeat(3 - bars);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        core.read(tag);
        channel = RadioTuning.clampChannel(tag.getInt("RadioChannel"));
        txLevel = tag.contains("RadioLevel") ? RadioTuning.clampLevel(tag.getInt("RadioLevel")) : RadioTuning.DEFAULT_LEVEL;
        bandWidth = RadioTuning.clampWidth(channel, tag.contains("RadioWidth") ? tag.getInt("RadioWidth") : 1);
        callChannel = tag.contains("RadioCallChannel") ? tag.getInt("RadioCallChannel") : -1;
        keepLoaded = tag.getBoolean("KeepChunkLoaded");
        route = Route.of(tag.getInt("Route"));
        rtiLock = CommsRelayBlockEntity.clampId(tag.getInt("RtiLock"));
        if (clientPacket) {
            rtiFound = tag.getBoolean("RtiFound");
            rtiId = tag.getInt("RtiId");
            rtiLabel = tag.getString("RtiLabel");
            rtiOn = tag.getBoolean("RtiOn");
            pingTime = tag.contains("PingTime") ? tag.getLong("PingTime") : Long.MIN_VALUE;
            pingFound = tag.getBoolean("PingFound");
            pingId = tag.getInt("PingId");
            pingBlocks = tag.getInt("PingBlocks");
            txAntennas = tag.getInt("RadioTx");
            rxAntennas = tag.getInt("RadioRx");
            reach = tag.getDouble("RadioReach");
            radioAvailable = !tag.getBoolean("RadioBroken");
            signalBars = tag.getInt("RadioSignal");
            signalMargin = tag.contains("RadioMargin") ? tag.getDouble("RadioMargin") : -1;
            interference = tag.getBoolean("RadioInterference");
            breakingUp = tag.getBoolean("RadioBreakingUp");
            airNoise = tag.getBoolean("RadioNoise");
            lastError = tag.contains("RadioError") ? tag.getString("RadioError") : null;
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        core.write(tag);
        tag.putInt("RadioChannel", channel);
        tag.putInt("RadioLevel", txLevel);
        tag.putInt("RadioWidth", bandWidth);
        tag.putInt("RadioCallChannel", callChannel);
        tag.putBoolean("KeepChunkLoaded", keepLoaded);
        tag.putInt("Route", route.ordinal());
        tag.putInt("RtiLock", rtiLock);
        if (clientPacket) {
            tag.putBoolean("RtiFound", rtiFound);
            tag.putInt("RtiId", rtiId);
            tag.putString("RtiLabel", rtiLabel);
            tag.putBoolean("RtiOn", rtiOn);
            if (pingTime != Long.MIN_VALUE) {
                tag.putLong("PingTime", pingTime);
            }
            tag.putBoolean("PingFound", pingFound);
            tag.putInt("PingId", pingId);
            tag.putInt("PingBlocks", pingBlocks);
            tag.putInt("RadioTx", txAntennas);
            tag.putInt("RadioRx", rxAntennas);
            tag.putDouble("RadioReach", reach);
            tag.putBoolean("RadioBroken", !radioAvailable);
            tag.putInt("RadioSignal", signalBars);
            tag.putDouble("RadioMargin", signalMargin);
            tag.putBoolean("RadioInterference", interference);
            tag.putBoolean("RadioBreakingUp", breakingUp);
            tag.putBoolean("RadioNoise", airNoise);
            if (lastError != null) {
                tag.putString("RadioError", lastError);
            }
        }
    }
}
