package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.thermal.climate.ClimateBalance;
import com.cio.createinteroperable.thermal.climate.ClimateDevice;
import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import com.cio.createinteroperable.thermal.climate.RoomEscapes;
import com.cio.createinteroperable.thermal.climate.RoomParticles;
import com.cio.createinteroperable.thermal.climate.RoomReadout;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.cio.createinteroperable.thermal.ThermalTooltip;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.aircon.AirconVenterBlockEntity;
import com.cio.createinteroperable.thermal.climate.RoomDemand;
import com.cio.createinteroperable.thermal.steam.SteamHearth;

/**
 * The Thermostat's brain. It reports into the flood-filled room it hangs in (as a device adding no heat) and, once a
 * second, controls every heater and air conditioner of that room to its set temperature:
 *
 * <ul>
 *   <li><b>Heaters</b> (Steam Hearths, Urban Decor radiators): while the room's natural temperature is below the
 *   setting, each gets the same throttle, the share of their combined maximum (their own valves' share) that holds
 *   the setting: the room's loss at the setting plus a proportional push toward it. They work visibly harder or
 *   lighter (WARM / HOT / BLAZING follow) and stop when no heat is needed. Off = throttle 0.</li>
 *   <li><b>Air conditioners</b>: the Aircon Motor behind each venter of the room is switched on or off with the
 *   thermostat, put in AUTO and given its set temperature ({@link AirconMotorUnit#thermostatControl}); AUTO already
 *   only cools when the room would be warmer than that.</li>
 * </ul>
 * Every controlled device says "Thermostat-controlled" in its goggles (and the motor's panel shows THERMOSTAT).
 *
 * <p>Several thermostats in one room stay in step: a change on one (knob, panel, computer) is copied to the others
 * at once, and each second the most recently changed settings win ({@link #stamp}).</p>
 *
 * <p>The readout synced to the client (goggles, screen, renderer, computer) covers the room (size, leaks, holes),
 * the devices, the steam they burn and its boiler cost in SU, the AC's watts and the room's efficiency (the share of
 * its heat load spent on its air rather than lost through leaks).</p>
 */
public class ThermostatBlockEntity extends SmartBlockEntity implements ClimateDevice, IHaveGoggleInformation {
    /** Control holds this long without being renewed (the thermostat renews every second). */
    private static final int HOLD_TICKS = 60;
    private static final int STEP_TICKS = 20;

    public enum Mode { OFF, IDLE, HEATING, COOLING, VENTILATING }

    private static final int SHORT_NONE = 0, SHORT_RADIATORS = 1, SHORT_STEAM = 2;
    /** Control steps in a row the radiators must go short of steam before it is reported (they take seconds to warm up). */
    private static final int STARVED_STEPS_TO_WARN = 4;

    // --- identity (saved; each its own) ---
    /** A name computers (and the goggles) know this one by; may be empty. */
    private String label = "";
    /**
     * An auxiliary thermometer instead of a thermostat (wrench or computer): it has no setting and controls nothing,
     * it only reports the temperature at its own spot, so the room's thermostats can steer the venters nearest it.
     */
    private boolean thermometer = false;
    public static final int MAX_LABEL = 32;
    /**
     * Leave open doors and gaps into rooms of its own network (rooms holding another thermostat or thermometer) out of
     * the escape warnings: heat going there is heat the network wants there.
     */
    private boolean ignoreNetworkDoors = true;
    /** AUTO DOORS (MAP tab, on by default): the zone's doors close 4 s after they open ({@link AutoDoors}). */
    private boolean autoDoors = true;
    /** EFFECTS tab: how much of the zone's room and venter particles are drawn (stamped on its rooms each beat). */
    private RoomParticles particles = RoomParticles.FULL;
    /** The zone as of the last beat, and the door closer that watches it (server only). */
    private List<ClimateRoom> lastZone = List.of();
    private final AutoDoors doorCloser = new AutoDoors();
    /** What AUTO DOORS is doing (synced): door blocks it watches, seconds until the next open one shuts (0 = none open). */
    private int doorsWatched, doorCloseSecs;

    // --- settings (saved; shared with the other thermostats of the room) ---
    private boolean on = false;
    private float setpointC = 20f;
    private boolean fahrenheit = false;
    /** When the settings last changed (game time); the newest wins among a room's thermostats. */
    private long stamp;
    /**
     * The rooms joined to this thermostat's zone on the MAP tab, each by one cell inside it ({@link ThermostatZones}).
     * Its own room is always in and never listed. Shared with the control thermostats of its own room like a setting.
     */
    private final List<BlockPos> zone = new ArrayList<>();

    // --- readout (server computes, client shows) ---
    private Mode mode = Mode.IDLE;
    private float actualC = Float.NaN, naturalC = Float.NaN;
    private int heaters, motors, motorsOn, peers;
    private float throttle, steam, su, watts, efficiency = Float.NaN;
    /** What every HVAC unit serving the zone could draw together, W (synced): the DRAW row's 100 %. */
    private float maxWatts;
    private RoomReadout room = RoomReadout.NONE;
    /** Whether the room's heaters can reach the setting: {@link #SHORT_NONE}, or what is holding them back. */
    private int shortfall = SHORT_NONE;
    private int starvedSteps;
    /** The mean of every sensor of the room (thermostats and thermometers, each at its own spot), C. */
    private float averageC = Float.NaN;
    /** Thermostats and thermometers of the room besides this one. */
    private int thermostatPeers, thermometerPeers;
    /** Venters whose nearest sensor is this one (it steers their dampers). */
    private int ventersNear;
    /** Where the room's heat or cold gets away to (see {@link RoomEscapes}); recomputed when the room changes. */
    private List<RoomEscapes.Escape> escapes = RoomEscapes.NONE;
    /** Seconds left before an open door on the room's edge counts (synced; 0 = none pending). */
    private int doorGraceSecs;
    /** How far the room's load has caught up after a change, percent (synced; 100 = settled). */
    private int mixPercent = 100;
    /** Seconds until the room is checked again, while it leaks (synced; 0 = no leak, or a check is due now). */
    private int rescanSecs;
    /** Below this a room's catch-up is worth showing; above it the readings barely move. */
    private static final int MIX_SHOWN_BELOW = 90;
    /** Rooms in this one's network, and how many of them read too cold / too warm for the setting (synced). */
    private int networkRooms = 1, roomsCold, roomsWarm;
    /** This control thermostat runs the network's rooms that have none of their own (synced). */
    private boolean leader;
    /** The HVAC units that served the zone on the last beat (server only): what the TURBO switch reaches. */
    private List<AirconMotorUnit> zoneUnits = List.of();
    /** Of {@link #motors}, how many have TURBO on, and how many venters it has wide open right now (synced). */
    private int turboUnits, turboVenters;
    /**
     * How hard everything serving the rooms works, 0..1 (synced): the output being made against what could be made
     * that way, over every hearth and HVAC unit together, so two units at a fifth each read a fifth, not "all they have".
     */
    private float effort;
    /** Quick control steps still to run after a setting changed, so the readout and the units follow within ticks. */
    private int quickSteps;
    private long nextQuickTick;
    private static final int QUICK_STEPS = 4, QUICK_STEP_TICKS = 5;

    /** Client side: the actual-temperature pointer's shown value, eased toward {@link #actualC} by the renderer. */
    public float shownActualC = Float.NaN;

    public ThermostatBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    // --- ClimateDevice ---

    @Override
    public List<BlockPos> climateSeeds() {
        return List.of(worldPosition);
    }

    @Override
    public int climateSensorY() {
        return worldPosition.getY() - 1;
    }

    @Override
    public BlockPos climateAnchor() {
        return worldPosition;
    }

    // --- settings ---

    public boolean isOn() {
        return on;
    }

    public float getSetpointC() {
        return setpointC;
    }

    public boolean isFahrenheit() {
        return fahrenheit;
    }

    public String getLabel() {
        return label;
    }

    public boolean isThermometer() {
        return thermometer;
    }

    /** The label, or "Thermostat" / "Thermometer" when it has none. */
    public String displayName() {
        if (!label.isBlank()) {
            return label;
        }
        return Lang.component(thermometer ? "thermostat.role.thermometer" : "thermostat.role.thermostat").getString();
    }

    public boolean ignoresNetworkDoors() {
        return ignoreNetworkDoors;
    }

    /** One cell in each room joined to this thermostat's zone (its own room not listed). A read-only view. */
    public List<BlockPos> zoneAnchors() {
        return Collections.unmodifiableList(zone);
    }

    /**
     * Server side: joins the room holding {@code cell} to this thermostat's zone ({@code join}), or takes it out.
     * Shared at once with the control thermostats of its own room.
     *
     * @return why it was refused, as a lang key; null when done
     */
    @Nullable
    public String applyZone(BlockPos cell, boolean join) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        if (thermometer) {
            return "thermostat.zone.refuse.thermometer";
        }
        ClimateRoom home = RoomClimates.roomOf(serverLevel, this);
        ClimateRoom target = RoomClimates.roomAt(serverLevel, cell);
        if (home == null || target == null) {
            return "thermostat.zone.refuse.nothing";
        }
        if (join) {
            List<ClimateRoom> current = ThermostatZones.zoneOf(serverLevel, this, home);
            if (current.contains(target)) {
                return null;
            }
            String why = ThermostatZones.joinRefusal(serverLevel, home, target, current.size());
            if (why != null) {
                return why;
            }
            // Forget anchors that no longer lead to a room of the zone, then remember this one.
            zone.removeIf(anchor -> {
                ClimateRoom r = RoomClimates.roomAt(serverLevel, anchor);
                return r == null || r == target || !current.contains(r);
            });
            zone.add(cell.immutable());
        } else {
            if (target == home) {
                return "thermostat.zone.refuse.home";
            }
            zone.removeIf(anchor -> RoomClimates.roomAt(serverLevel, anchor) == target);
        }
        stamp = Math.max(serverLevel.getGameTime(), stamp + 1);
        stepSoon(serverLevel.getGameTime());
        setChanged();
        sendData();
        for (ThermostatBlockEntity peer : ThermostatZones.controlsIn(home)) {
            if (peer != this) {
                peer.adopt(this);
            }
        }
        return null;
    }

    /** Note block pitch 6 (C): what a note block on dirt (the harp) plays, and the colour of its note particle. */
    private static final int CHIME_NOTE = 6;

    /** AUTO DOORS just shut a door: a harp C from the thermostat and a note rising from it, as a note block does. */
    private void chimeDoorClosed(ServerLevel level) {
        float pitch = (float) Math.pow(2.0, (CHIME_NOTE - 12) / 12.0);
        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HARP.value(),
                net.minecraft.sounds.SoundSource.RECORDS, 3.0f, pitch);
        // Count 0: the "offset" is the particle's motion, and a note particle takes its colour from x (pitch / 24).
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE, worldPosition.getX() + 0.5,
                worldPosition.getY() + 1.2, worldPosition.getZ() + 0.5, 0, CHIME_NOTE / 24.0, 0.0, 0.0, 1.0);
    }

    private void showDoors(int watched, int closeSecs) {
        if (watched != doorsWatched || closeSecs != doorCloseSecs) {
            doorsWatched = watched;
            doorCloseSecs = closeSecs;
            sendData();
        }
    }

    /** Door blocks AUTO DOORS watches on the zone's edges (both halves of a door count). */
    public int doorsWatched() {
        return doorsWatched;
    }

    /** Seconds until AUTO DOORS shuts the next open door; 0 when none is open. */
    public int doorCloseSecs() {
        return doorCloseSecs;
    }

    /** AUTO DOORS: the zone's doors close 4 s after they open. */
    public boolean autoDoors() {
        return autoDoors;
    }

    /** Server side: AUTO DOORS from the MAP tab or a computer; the zone's other thermostats take it too. */
    public void applyAutoDoors(boolean autoDoors) {
        if (thermometer || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        setAutoDoors(autoDoors);
        ClimateRoom current = RoomClimates.roomOf(serverLevel, this);
        if (current != null) {
            for (ThermostatBlockEntity peer : networkPeers(network(serverLevel, current))) {
                if (!peer.thermometer) {
                    peer.setAutoDoors(autoDoors);
                }
            }
        }
    }

    /** EFFECTS: how much of the zone's in-room particles are drawn. */
    public RoomParticles particles() {
        return particles;
    }

    /** Server side: the EFFECTS setting from the screen or a computer; the zone's other thermostats take it too. */
    public void applyParticles(RoomParticles particles) {
        if (thermometer || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        setParticles(particles);
        ClimateRoom current = RoomClimates.roomOf(serverLevel, this);
        if (current != null) {
            List<ClimateRoom> zone = network(serverLevel, current);
            for (ThermostatBlockEntity peer : networkPeers(zone)) {
                if (!peer.thermometer) {
                    peer.setParticles(particles);
                }
            }
            stampParticles(zone, serverLevel.getGameTime()); // at once, not on the next beat
        }
    }

    private void setParticles(RoomParticles particles) {
        if (this.particles != particles) {
            this.particles = particles;
            setChanged();
            sendData();
        }
    }

    /** One thermostat per zone stamps the EFFECTS setting on its rooms: the lowest placed, so two never take turns. */
    private boolean stampsParticles(List<ThermostatBlockEntity> others) {
        for (ThermostatBlockEntity other : others) {
            if (!other.thermometer && other.getBlockPos().asLong() < worldPosition.asLong()) {
                return false;
            }
        }
        return true;
    }

    private void stampParticles(List<ClimateRoom> zone, long now) {
        for (ClimateRoom room : zone) {
            room.stampParticles(particles, now);
        }
    }

    private void setAutoDoors(boolean autoDoors) {
        if (this.autoDoors != autoDoors) {
            this.autoDoors = autoDoors;
            setChanged();
            sendData();
        }
    }

    /** Server side: label and role, keeping the door option. */
    public void applyIdentity(String label, boolean thermometer) {
        applyIdentity(label, thermometer, ignoreNetworkDoors);
    }

    /** Server side: a new label, role and door option (screen, wrench, computer). A thermostat again takes the network's newest settings. */
    public void applyIdentity(String label, boolean thermometer, boolean ignoreNetworkDoors) {
        this.ignoreNetworkDoors = ignoreNetworkDoors;
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        String clean = label == null ? "" : label.strip();
        this.label = clean.length() > MAX_LABEL ? clean.substring(0, MAX_LABEL) : clean;
        boolean becameThermostat = this.thermometer && !thermometer;
        this.thermometer = thermometer;
        if (becameThermostat) {
            ClimateRoom current = RoomClimates.roomOf(serverLevel, this);
            if (current != null) {
                for (ThermostatBlockEntity peer : networkPeers(network(serverLevel, current))) {
                    if (!peer.thermometer) {
                        adopt(peer);
                    }
                }
            }
        }
        setChanged();
        sendData();
    }

    /** Server side: new settings from a player or a computer; copied to the room's other thermostats at once. */
    public void applySettings(boolean on, float setpointC, boolean fahrenheit) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (thermometer) {
            // A thermometer has no setting of its own; only its display scale.
            this.fahrenheit = fahrenheit;
            setChanged();
            sendData();
            return;
        }
        this.on = on;
        this.setpointC = Float.isFinite(setpointC)
                ? Mth.clamp(setpointC, ThermostatDial.MIN_SET_C, ThermostatDial.MAX_SET_C) : this.setpointC;
        this.fahrenheit = fahrenheit;
        this.stamp = Math.max(serverLevel.getGameTime(), stamp + 1);
        stepSoon(serverLevel.getGameTime());
        setChanged();
        sendData();
        ClimateRoom current = RoomClimates.roomOf(serverLevel, this);
        if (current != null) {
            for (ThermostatBlockEntity peer : networkPeers(network(serverLevel, current))) {
                if (!peer.thermometer) {
                    peer.adopt(this);
                }
            }
        }
    }

    private void adopt(ThermostatBlockEntity from) {
        if (thermometer || from.thermometer || from.stamp <= stamp) {
            return;
        }
        on = from.on;
        setpointC = from.setpointC;
        fahrenheit = from.fahrenheit;
        stamp = from.stamp;
        if (level instanceof ServerLevel serverLevel && RoomClimates.roomOf(serverLevel, from) == RoomClimates.roomOf(serverLevel, this)) {
            // Thermostats of one room run one zone; one in another room of the zone (none can be) keeps its own.
            zone.clear();
            zone.addAll(from.zone);
        }
        if (level != null) {
            stepSoon(level.getGameTime());
        }
        setChanged();
        sendData();
    }

    /** Runs a few control steps right away instead of on the once-a-second beat (a setting just changed). */
    private void stepSoon(long now) {
        quickSteps = QUICK_STEPS;
        nextQuickTick = now + 1;
    }

    /** The same flood-filled room's other thermostats and thermometers. */
    private List<ThermostatBlockEntity> peersIn(ClimateRoom current) {
        List<ThermostatBlockEntity> list = new ArrayList<>();
        for (ClimateDevice device : current.devices()) {
            if (device instanceof ThermostatBlockEntity other && other != this && !other.isRemoved()) {
                list.add(other);
            }
        }
        return list;
    }

    /**
     * This one's zone ({@link ThermostatZones}): its own room and the rooms joined to it on the MAP tab; for a
     * thermometer, the zone of whoever runs its room. Doors join nothing. (Kept under its old name, "network", for
     * the readout, the goggles and computers.)
     */
    private List<ClimateRoom> network(ServerLevel level, ClimateRoom current) {
        return ThermostatZones.zoneFor(level, this, current);
    }

    /** Every other thermostat and thermometer of the network. */
    private List<ThermostatBlockEntity> networkPeers(List<ClimateRoom> net) {
        List<ThermostatBlockEntity> list = new ArrayList<>();
        Set<ThermostatBlockEntity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ClimateRoom room : net) {
            for (ClimateDevice device : room.devices()) {
                if (device instanceof ThermostatBlockEntity other && other != this && !other.isRemoved() && seen.add(other)) {
                    list.add(other);
                }
            }
        }
        return list;
    }

    // --- ticking ---

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        ClimateRoom current = RoomClimates.report(serverLevel, this, 0.0);
        long now = serverLevel.getGameTime();
        if (!thermometer && on && autoDoors) {
            if ((now + worldPosition.hashCode()) % AutoDoors.POLL_TICKS == 0) {
                if (doorCloser.tick(serverLevel, lastZone, now) > 0) {
                    chimeDoorClosed(serverLevel);
                }
                showDoors(doorCloser.watched(), (doorCloser.nextCloseTicks() + 19) / 20);
            }
        } else {
            doorCloser.clear();
            showDoors(doorsWatched, 0);
        }
        boolean beat = (now + worldPosition.hashCode()) % STEP_TICKS == 0;
        boolean quick = quickSteps > 0 && now >= nextQuickTick;
        if (!beat && !quick) {
            return;
        }
        if (quick) {
            // Right after a change: the units take the new setting, then the readout follows what they do.
            quickSteps--;
            nextQuickTick = now + QUICK_STEP_TICKS;
        }
        List<ClimateRoom> net = network(serverLevel, current);
        lastZone = net;
        List<ThermostatBlockEntity> others = networkPeers(net);
        if (!thermometer && stampsParticles(others)) {
            stampParticles(net, now);
        }
        int thermostats = 0, thermometers = 0;
        for (ThermostatBlockEntity other : others) {
            adopt(other);
            if (other.thermometer) {
                thermometers++;
            } else {
                thermostats++;
            }
        }
        peers = others.size();
        thermostatPeers = thermostats;
        thermometerPeers = thermometers;
        networkRooms = net.size();
        updateEscapes(current, net);
        int grace = (current.doorGraceTicksLeft(now) + 19) / 20;
        int mix = Math.min(100, (int) Math.floor(current.mixProgress() * 100));
        if (mix >= MIX_SHOWN_BELOW) {
            mix = 100;
        }
        // While air gets out, count down to the next look at the room, so a player who just closed a hole knows when
        // the warning will clear (at most 5 s).
        int recheck = current.leakFaces() > 0 || !escapes.isEmpty() ? (current.ticksToRescan(now) + 19) / 20 : 0;
        // Whole seconds of the counts; the mix in steps of 5 % so a slow ease doesn't send every second.
        if (grace != doorGraceSecs || mix / 5 != mixPercent / 5 || recheck != rescanSecs) {
            doorGraceSecs = grace;
            mixPercent = mix;
            rescanSecs = recheck;
            sendData();
        }
        List<Sensor> sensors = sensors(serverLevel, current, others);
        if (thermometer) {
            report(serverLevel, current, net, others, sensors);
        } else {
            control(serverLevel, current, net, others, sensors);
        }
    }

    /**
     * Recomputes {@link #escapes} from the room's holes and open doors (cheap: no flood), each beat; a changed list goes
     * to the clients at once. With {@link #ignoreNetworkDoors}, spills into rooms of the same network are left out.
     */
    private void updateEscapes(ClimateRoom current, List<ClimateRoom> net) {
        Set<ClimateRoom> network = Collections.newSetFromMap(new IdentityHashMap<>());
        if (ignoreNetworkDoors) {
            network.addAll(net);
        }
        List<RoomEscapes.Escape> fresh = RoomEscapes.of(current, network::contains);
        if (!fresh.equals(escapes)) {
            escapes = fresh;
            sendData();
        }
    }

    /** The temperature at a sensor's own spot: one block below it, where a player stands. */
    private static double readingAt(ClimateRoom room, BlockPos sensor) {
        return room.temperatureAtC(sensor.getY() - 1);
    }

    /** One thermostat or thermometer of the network, its room and its reading. */
    private record Sensor(ThermostatBlockEntity block, ClimateRoom room, double readingC) {
    }

    /** Every sensor of the network (this one first) with its own room and reading. */
    private List<Sensor> sensors(ServerLevel level, ClimateRoom current, List<ThermostatBlockEntity> others) {
        List<Sensor> list = new ArrayList<>();
        list.add(new Sensor(this, current, readingAt(current, worldPosition)));
        for (ThermostatBlockEntity other : others) {
            ClimateRoom room = RoomClimates.roomOf(level, other);
            if (room != null) {
                list.add(new Sensor(other, room, readingAt(room, other.getBlockPos())));
            }
        }
        return list;
    }

    /** The sensor of {@code room} nearest {@code pos}, or null when the room has none. */
    @Nullable
    private static Sensor nearestIn(List<Sensor> sensors, ClimateRoom room, BlockPos pos) {
        Sensor best = null;
        double bestD = Double.MAX_VALUE;
        for (Sensor s : sensors) {
            if (s.room != room) {
                continue;
            }
            double d = s.block.getBlockPos().distSqr(pos);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    /** A room's reading: the mean of its sensors, or its own mean temperature when it has none. */
    /**
     * How the room's sensors read its offset from the baseline, on average: the stratification at their heights
     * ({@link ClimateRoom#sensorFactor}) for the way the setting holds the room (warm or cool); 1 with no sensor in it.
     */
    private double sensorFactor(List<Sensor> sensors, ClimateRoom room) {
        boolean warm = setpointC >= room.baselineC();
        double sum = 0;
        int n = 0;
        for (Sensor s : sensors) {
            if (s.room == room && !Double.isNaN(s.readingC)) {
                sum += room.sensorFactor(s.block.getBlockPos().getY() - 1, warm);
                n++;
            }
        }
        return n > 0 ? sum / n : 1.0;
    }

    private static double roomReading(List<Sensor> sensors, ClimateRoom room) {
        double sum = 0;
        int n = 0;
        for (Sensor s : sensors) {
            if (s.room == room && !Double.isNaN(s.readingC)) {
                sum += s.readingC;
                n++;
            }
        }
        return n > 0 ? sum / n : room.temperatureC();
    }

    private static float average(List<Sensor> sensors, ClimateRoom room) {
        double r = roomReading(sensors, room);
        return Double.isNaN(r) ? Float.NaN : (float) r;
    }

    /** The control thermostat that runs the network's rooms without one of their own: the lowest-placed position. */
    private static boolean leads(ThermostatBlockEntity candidate, List<Sensor> sensors) {
        for (Sensor s : sensors) {
            if (!s.block.thermometer && s.block.getBlockPos().asLong() < candidate.getBlockPos().asLong()) {
                return false;
            }
        }
        return true;
    }

    /**
     * A thermometer: reads its spot, shows the network's setting and state (from its control thermostat), counts the
     * venters of its own room it steers.
     */
    private void report(ServerLevel serverLevel, ClimateRoom current, List<ClimateRoom> net, List<ThermostatBlockEntity> others,
                        List<Sensor> sensors) {
        float local = (float) sensors.get(0).readingC;
        float avg = average(sensors, current);
        ThermostatBlockEntity control = null;
        for (ThermostatBlockEntity other : others) {
            if (!other.thermometer && (control == null || other.getBlockPos().asLong() < control.getBlockPos().asLong())) {
                control = other;
            }
        }
        Mode newMode = control == null ? Mode.IDLE : control.mode;
        float newEffort = control == null ? 0f : control.effort;
        if (control != null) {
            // Shown only: a thermometer never sets anything.
            setpointC = control.setpointC;
            on = control.on;
        }
        int near = 0;
        for (ClimateDevice device : current.devices()) {
            if (device instanceof AirconVenterBlockEntity venter) {
                Sensor nearest = nearestIn(sensors, current, venter.getBlockPos());
                if (nearest != null && nearest.block == this) {
                    near++;
                }
            }
        }
        int cold = 0, warm = 0;
        for (ClimateRoom room : net) {
            double r = roomReading(sensors, room);
            if (r < setpointC - ROOM_OFF_C) {
                cold++;
            } else if (r > setpointC + ROOM_OFF_C) {
                warm++;
            }
        }
        boolean changed = newMode != mode || near != ventersNear || differs(actualC, local) || differs(averageC, avg)
                || differs(naturalC, (float) current.naturalC()) || cold != roomsCold || warm != roomsWarm
                || Math.abs(newEffort - effort) > 0.01f;
        mode = newMode;
        effort = newEffort;
        ventersNear = near;
        actualC = local;
        averageC = avg;
        roomsCold = cold;
        roomsWarm = warm;
        naturalC = (float) current.naturalC();
        RoomReadout freshRoom = RoomReadout.of(current);
        changed |= freshRoom.differsFrom(room);
        room = freshRoom;
        if (changed || serverLevel.getGameTime() % 100 == 0) {
            sendData();
        }
    }

    /** A room this far from the setting (C) counts as too cold or too warm for the network. */
    private static final double ROOM_OFF_C = 0.5;

    /**
     * A control thermostat, once a second. It runs its own room, and, when it leads the network (see {@link #leads}),
     * every network room without a control thermostat of its own. Per room: the heaters get the throttle that holds
     * that room's reading at the setting; every venter is steered by the nearest sensor of its own room, and a room that
     * is already right closes its venters while another room of the network needs the same air, so a shared HVAC unit
     * sends its air where it is needed; the HVAC units behind the venters are switched and set.
     */
    private void control(ServerLevel serverLevel, ClimateRoom current, List<ClimateRoom> net, List<ThermostatBlockEntity> others,
                         List<Sensor> sensors) {
        long now = serverLevel.getGameTime();
        long until = now + HOLD_TICKS;
        boolean lead = leads(this, sensors);
        Set<ClimateRoom> withControl = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Sensor s : sensors) {
            if (!s.block.thermometer) {
                withControl.add(s.room);
            }
        }
        List<ClimateRoom> controlled = new ArrayList<>();
        controlled.add(current);
        if (lead) {
            for (ClimateRoom r : net) {
                if (r != current && !withControl.contains(r)) {
                    controlled.add(r);
                }
            }
        }
        // Which rooms of the network are off the setting.
        Map<ClimateRoom, Double> readings = new IdentityHashMap<>();
        int cold = 0, warm = 0;
        for (ClimateRoom r : net) {
            double reading = roomReading(sensors, r);
            readings.put(r, reading);
            if (reading < setpointC - ROOM_OFF_C) {
                cold++;
            } else if (reading > setpointC + ROOM_OFF_C) {
                warm++;
            }
        }

        List<SteamHearth> ownHeaters = new ArrayList<>();
        List<AirconVenterBlockEntity> allVenters = new ArrayList<>();
        Set<AirconMotorUnit> units = Collections.newSetFromMap(new IdentityHashMap<>());
        double ownCapacity = 0;
        float ownThrottle = 0f;
        boolean anyThrottle = false;
        int heaterCount = 0;
        int near = 0;
        float steamNow = 0f;
        double hearthCapacity = 0, hearthAsk = 0;
        // This room's open venters fed by each unit, for the units' share of its heating (shortfall).
        Map<AirconMotorUnit, Integer> ownRoomVenters = new IdentityHashMap<>();
        int ownMeteringVenters = 0;
        for (ClimateRoom r : controlled) {
            double reading = readings.getOrDefault(r, r.temperatureC());
            // The room's exact need, handed out: outside air, then the hearths, then conditioned air (RoomDemand).
            RoomDemand.Plan plan = on ? RoomDemand.plan(r, setpointC, reading, sensorFactor(sensors, r), true, now)
                    : RoomDemand.Plan.NONE;
            List<SteamHearth> heaterList = new ArrayList<>();
            for (ClimateDevice device : r.devices()) {
                if (device instanceof SteamHearth hearth && !hearth.isRemoved()) {
                    heaterList.add(hearth);
                } else if (device instanceof AirconVenterBlockEntity venter && !venter.isRemoved()) {
                    allVenters.add(venter);
                    for (BlockPos motor : venter.feedingMotors()) {
                        if (serverLevel.isLoaded(motor) && serverLevel.getBlockEntity(motor) instanceof AirconMotorBottomInfo info) {
                            units.add(info.unit());
                            if (r == current && venter.canMeter()) {
                                ownRoomVenters.merge(info.unit(), 1, Integer::sum);
                            }
                        }
                    }
                    if (r == current && venter.canMeter()) {
                        ownMeteringVenters++;
                    }
                    venter.markThermostat(until);
                    if (on) {
                        venter.meter(plan.outsidePerVenter(), plan.airPerVenter(), until);
                    }
                    Sensor sensor = nearestIn(sensors, r, venter.getBlockPos());
                    if (sensor != null && sensor.block == this) {
                        near++;
                    }
                    steamNow += (float) venter.heatingHU();
                }
            }
            double capacity = 0;
            for (SteamHearth hearth : heaterList) {
                capacity += hearth.maxHeatHU();
            }
            float throttleR = on ? plan.hearthThrottle() : 0f;
            for (SteamHearth hearth : heaterList) {
                hearth.thermostatThrottle(throttleR, until);
                steamNow += (float) hearth.heatOutputHU();
            }
            hearthCapacity += capacity;
            hearthAsk += capacity * throttleR;
            anyThrottle |= throttleR > 0.02f;
            heaterCount += heaterList.size();
            if (r == current) {
                ownHeaters = heaterList;
                ownCapacity = capacity;
                ownThrottle = throttleR;
            }
        }
        int running = 0;
        float drawn = 0f, maxDraw = 0f;
        boolean cooling = false;
        boolean unitHeating = false;
        boolean ventilating = false;
        for (AirconVenterBlockEntity venter : allVenters) {
            ventilating |= venter.isVentilating();
        }
        double coolCapacity = 0, coolOutput = 0, unitHeatCapacity = 0, unitHeatOutput = 0, unitHeatReach = 0;
        int turboOn = 0, boosting = 0;
        for (AirconMotorUnit unit : units) {
            unit.thermostatControl(on, setpointC, until);
            if (unit.isTurbo()) {
                turboOn++;
                boosting += unit.boostingVenters();
            }
            if (unit.isOn()) {
                running++;
            }
            drawn += unit.watts();
            maxDraw += unit.maxWatts();
            // A unit working toward the setting counts, purging or ramping included; one winding a run down does not.
            if (unit.isCallingFor(AirconMotorUnit.Air.COOL)) {
                cooling = true;
            } else if (unit.isCallingFor(AirconMotorUnit.Air.HEAT)) {
                unitHeating = true;
            }
            coolCapacity += unit.capacityHU(AirconMotorUnit.Air.COOL);
            coolOutput += unit.outputHU(AirconMotorUnit.Air.COOL);
            unitHeatCapacity += unit.capacityHU(AirconMotorUnit.Air.HEAT);
            unitHeatOutput += unit.outputHU(AirconMotorUnit.Air.HEAT);
            int mine = ownRoomVenters.getOrDefault(unit, 0);
            if (mine > 0) {
                // A unit feeding several rooms gives this one its venters' share.
                unitHeatReach += unit.heatReachHU() * Math.min(1.0, mine / (double) Math.max(1, unit.getFedVenterCount()));
            }
        }
        unitHeatReach = Math.min(unitHeatReach, ownMeteringVenters * RoomDemand.VENTER_AIR_HU);

        double natural = current.naturalC();
        double local = sensors.get(0).readingC;
        float avg = average(sensors, current);
        double temperature = Float.isNaN(avg) ? local : avg;
        Mode newMode = !on ? Mode.OFF : anyThrottle || unitHeating ? Mode.HEATING : cooling ? Mode.COOLING
                : ventilating ? Mode.VENTILATING : Mode.IDLE;
        float newEffort = newMode == Mode.HEATING
                ? share(hearthAsk + unitHeatOutput, hearthCapacity + unitHeatCapacity)
                : newMode == Mode.COOLING ? share(coolOutput, coolCapacity) : 0f;
        boolean heating = newMode == Mode.HEATING || (newMode != Mode.COOLING && !Double.isNaN(natural) && current.baselineC() < setpointC);
        double airLoad = current.airBlocks() * ClimateBalance.blockLoss();
        float newEfficiency = (float) (airLoad / current.loadPerC(heating));

        int newShortfall = judgeShortfall(current, !ownHeaters.isEmpty(), ownCapacity, unitHeatReach, steamNow, ownThrottle, temperature);
        boolean changed = newShortfall != shortfall || newMode != mode || heaterCount != heaters || units.size() != motors || running != motorsOn
                || Math.abs(ownThrottle - throttle) > 0.01f || Math.abs(steamNow - steam) > 0.1f
                || Math.abs(drawn - watts) > 5f || differs(actualC, (float) local) || differs(averageC, avg) || differs(naturalC, (float) natural)
                || differs(efficiency, newEfficiency) || cold != roomsCold || warm != roomsWarm || lead != leader
                || Math.abs(newEffort - effort) > 0.01f;
        RoomReadout freshRoom = RoomReadout.of(current);
        changed |= freshRoom.differsFrom(room);
        mode = newMode;
        shortfall = newShortfall;
        heaters = heaterCount;
        motors = units.size();
        motorsOn = running;
        throttle = ownThrottle;
        steam = steamNow;
        su = (float) suFor(steamNow);
        changed |= Math.abs(maxDraw - maxWatts) > 5f || turboOn != turboUnits || boosting != turboVenters;
        zoneUnits = List.copyOf(units);
        turboUnits = turboOn;
        turboVenters = boosting;
        watts = drawn;
        maxWatts = maxDraw;
        actualC = (float) local;
        averageC = avg;
        ventersNear = near;
        roomsCold = cold;
        roomsWarm = warm;
        leader = lead;
        naturalC = (float) natural;
        efficiency = newEfficiency;
        effort = newEffort;
        room = freshRoom;
        if (changed) {
            sendData();
        }
    }

    private static float share(double part, double whole) {
        return whole > 1e-6 ? (float) Mth.clamp(part / whole, 0.0, 1.0) : 0f;
    }

    /**
     * Can the radiators get this room to the setting? Wide open, they and the HVAC units' heat in this room
     * ({@code unitReach}) settle it {@code (capacity + unitReach) / load} above where it would sit without them. Short by
     * a degree or more (back to fine under half a degree, so it doesn't flicker) means too few radiators, or valves too
     * far shut. Otherwise, radiators that are asked for heat but keep getting far too little steam for it are starved.
     */
    private int judgeShortfall(ClimateRoom current, boolean anyHeater, double capacity, double unitReach, double steamNow,
                               float newThrottle, double temperature) {
        if (!on || !anyHeater || Double.isNaN(current.naturalC())) {
            starvedSteps = 0;
            return SHORT_NONE;
        }
        double shortC = setpointC - current.baselineC() - (capacity + unitReach + current.linkHeatHU()) / current.loadPerC(true);
        if (shortC > (shortfall == SHORT_RADIATORS ? 0.5 : 1.0)) {
            starvedSteps = 0;
            return SHORT_RADIATORS;
        }
        boolean starved = newThrottle > 0.05f && temperature < setpointC - 1.0 && steamNow < 0.6 * newThrottle * capacity;
        starvedSteps = starved ? starvedSteps + 1 : 0;
        return starvedSteps >= STARVED_STEPS_TO_WARN ? SHORT_STEAM : SHORT_NONE;
    }

    /** What the screen should warn about: a lang key, or null. */
    @org.jetbrains.annotations.Nullable
    public String shortfallScreenKey() {
        return shortfall == SHORT_RADIATORS ? "thermostat.screen.short_radiators"
                : shortfall == SHORT_STEAM ? "thermostat.screen.short_steam" : null;
    }

    private static boolean differs(float a, float b) {
        if (Float.isNaN(a) || Float.isNaN(b)) {
            return Float.isNaN(a) != Float.isNaN(b);
        }
        return Math.abs(a - b) > 0.05f;
    }

    /** What {@code steamPerTick} mB/t costs a boiler in SU: that share of a Steam Engine's output at heat level 1. */
    public static double suFor(double steamPerTick) {
        double engines = steamPerTick / ClimateBalance.steamPerEngine();
        try {
            double perEngine = 16 * BlockStressValues.getCapacity(
                    BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "steam_engine")));
            return engines * perEngine;
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }

    // --- readout getters (both sides) ---

    public Mode mode() {
        return mode;
    }

    public float actualC() {
        return actualC;
    }

    public float naturalC() {
        return naturalC;
    }

    public int heaters() {
        return heaters;
    }

    /** What the zone's air is doing beyond plain heating or cooling (status lines). */
    public enum Detail {
        NONE,
        /** TURBO has the units heating although it is warmer outside than the setting. */
        TURBO_HEATING,
        /** TURBO has the units cooling although it is colder outside than the setting. */
        TURBO_COOLING,
        /** Cooling, but the room is colder than the setting: the cooling is eased so the room warms up to it. */
        COOLING_EASED,
        /** Heating, but the room is warmer than the setting: the heat is eased so the room cools down to it. */
        HEATING_EASED
    }

    /** Which {@link Detail} the zone's status line should give (both sides, from synced values). */
    public Detail detail() {
        boolean outsideKnown = Float.isFinite(naturalC);
        if (mode == Mode.HEATING && turboUnits > 0 && outsideKnown && naturalC > setpointC) {
            return Detail.TURBO_HEATING;
        }
        if (mode == Mode.COOLING && turboUnits > 0 && outsideKnown && naturalC < setpointC) {
            return Detail.TURBO_COOLING;
        }
        if (mode == Mode.COOLING && Float.isFinite(actualC) && actualC < setpointC - 0.25f) {
            return Detail.COOLING_EASED;
        }
        if (mode == Mode.HEATING && Float.isFinite(actualC) && actualC > setpointC + 0.25f) {
            return Detail.HEATING_EASED;
        }
        return Detail.NONE;
    }

    /** How many of the zone's HVAC units have TURBO on (of {@link #motors()}). */
    public int turboUnits() {
        return turboUnits;
    }

    /** How many venters TURBO has wide open across the zone's units right now. */
    public int turboVenters() {
        return turboVenters;
    }

    /**
     * Server side: the panel's TURBO switch. It is the HVAC units' own setting, so this sets it on every unit serving
     * the zone ({@link AirconMotorUnit#setTurbo}) and their panels show it; switching it on a unit shows here on the
     * next beat. A thermometer controls nothing.
     */
    public void applyTurbo(boolean turbo) {
        if (thermometer || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        int count = 0;
        for (AirconMotorUnit unit : zoneUnits) {
            if (unit.owner().isRemoved()) {
                continue;
            }
            unit.setTurbo(turbo);
            count++;
        }
        turboUnits = turbo ? count : 0;
        if (!turbo) {
            turboVenters = 0;
        }
        stepSoon(serverLevel.getGameTime());
        sendData();
    }

    public int motors() {
        return motors;
    }

    public int motorsOn() {
        return motorsOn;
    }

    public int peers() {
        return peers;
    }

    public int thermostatPeers() {
        return thermostatPeers;
    }

    public int thermometerPeers() {
        return thermometerPeers;
    }

    /** The mean reading of every sensor of the room, C; NaN before the first reading. */
    public float averageC() {
        return averageC;
    }

    public int ventersNear() {
        return ventersNear;
    }

    /** Seconds before an open edge door counts (0 = none). */
    public int doorGraceSecs() {
        return doorGraceSecs;
    }

    /** Seconds until the room is checked again while it leaks; 0 when it doesn't leak or a check is due now. */
    public int rescanSecs() {
        return rescanSecs;
    }

    /** How far the room has caught up after a change, percent; 100 = settled (or close enough not to show). */
    public int mixPercent() {
        return mixPercent;
    }

    /** Whether anything is still moving the room's numbers: a door in its grace, or a catch-up worth showing. */
    public boolean settling() {
        return doorGraceSecs > 0 || mixPercent < 100;
    }

    public List<RoomEscapes.Escape> escapes() {
        return escapes;
    }

    /** The network's other thermostats and thermometers, server side (computers). */
    public List<ThermostatBlockEntity> serverPeers() {
        ClimateRoom current = serverRoom();
        return current == null || !(level instanceof ServerLevel serverLevel) ? List.of() : networkPeers(network(serverLevel, current));
    }

    /** The network's rooms, this one's first, server side (computers). */
    public List<ClimateRoom> serverNetwork() {
        ClimateRoom current = serverRoom();
        return current == null || !(level instanceof ServerLevel serverLevel) ? List.of() : network(serverLevel, current);
    }

    /** The reading at a sensor's spot in its own room, server side (computers); NaN without a room. */
    public double serverReadingAt(BlockPos sensor) {
        ClimateRoom room = level == null ? null : RoomClimates.roomAt(level, sensor);
        return room == null ? Double.NaN : readingAt(room, sensor);
    }

    /** The network's venters, in a stable order (computers number them from 1). Server side. */
    public List<AirconVenterBlockEntity> serverVenters() {
        List<AirconVenterBlockEntity> list = new ArrayList<>();
        for (ClimateRoom r : serverNetwork()) {
            for (ClimateDevice device : r.devices()) {
                if (device instanceof AirconVenterBlockEntity venter && !venter.isRemoved()) {
                    list.add(venter);
                }
            }
        }
        list.sort(java.util.Comparator.comparingInt((AirconVenterBlockEntity v) -> v.getBlockPos().getY())
                .thenComparingInt(v -> v.getBlockPos().getX()).thenComparingInt(v -> v.getBlockPos().getZ()));
        return list;
    }

    /** The sensor of the venter's own room nearest {@code pos} (this one or a network peer), server side; null if none. */
    @Nullable
    public ThermostatBlockEntity serverNearestSensor(BlockPos pos) {
        ClimateRoom current = serverRoom();
        ClimateRoom room = level == null ? null : RoomClimates.roomAt(level, pos);
        if (current == null || room == null || !(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        Sensor s = nearestIn(sensors(serverLevel, current, networkPeers(network(serverLevel, current))), room, pos);
        return s == null ? null : s.block;
    }

    public int networkRooms() {
        return networkRooms;
    }

    public int roomsCold() {
        return roomsCold;
    }

    public int roomsWarm() {
        return roomsWarm;
    }

    public boolean isLeader() {
        return leader;
    }

    public float throttle() {
        return throttle;
    }

    public float steam() {
        return steam;
    }

    public float su() {
        return su;
    }

    /** What all the zone's HVAC units could draw together, W. */
    public float maxWatts() {
        return maxWatts;
    }

    public float watts() {
        return watts;
    }

    /** How hard the hearths and HVAC units serving the rooms work together, 0..1 (see {@link #effort}). */
    public float effort() {
        return effort;
    }

    /** Share of the room's heat load spent on its air (the rest leaks out), 0..1; NaN before the first reading. */
    public float efficiency() {
        return efficiency;
    }

    public RoomReadout room() {
        return room;
    }

    /** The server's room (computers' detailed queries); null client side. */
    @Nullable
    public ClimateRoom serverRoom() {
        return level == null ? null : RoomClimates.roomOf(level, this);
    }

    /** Whether the room reads within a degree of the setting (only then is an idle thermostat "just right"). */
    public boolean atSetting() {
        return Float.isNaN(actualC) || Math.abs(actualC - setpointC) <= 1.0f;
    }

    // --- goggles ---

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (thermometer) {
            ThermalTooltip.title(tooltip, "thermostat.title_thermometer");
            if (!label.isBlank()) {
                ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermostat.tip.label", label);
            }
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermostat.tip.thermometer_reading",
                    ThermostatDial.format(actualC, fahrenheit), ThermostatDial.format(averageC, fahrenheit));
            if (room.open()) {
                ThermalTooltip.problem(tooltip, "climate.tip.open_space");
            }
            if (!isPlayerSneaking) {
                shortFooter(tooltip);
                return true;
            }
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, thermostatPeers > 0 ? "thermostat.tip.thermometer_helping"
                    : "thermostat.tip.thermometer_alone", ventersNear);
            addNetworkLine(tooltip);
            addDetailLeakLines(tooltip, false);
            return true;
        }
        ThermalTooltip.title(tooltip, "thermostat.title");
        if (!label.isBlank()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermostat.tip.label", label);
        }
        ThermalTooltip.line(tooltip, switch (mode) {
            case HEATING -> ThermalTooltip.WARM;
            case COOLING, VENTILATING -> ThermalTooltip.COLD;
            case IDLE -> ThermalTooltip.GOOD;
            case OFF -> ThermalTooltip.CALM;
        }, switch (detail()) {
            case TURBO_HEATING -> "thermostat.tip.mode.turbo_heating";
            case TURBO_COOLING -> "thermostat.tip.mode.turbo_cooling";
            case COOLING_EASED -> "thermostat.tip.mode.cooling_eased";
            case HEATING_EASED -> "thermostat.tip.mode.heating_eased";
            case NONE -> mode == Mode.IDLE && !atSetting() ? "thermostat.tip.mode.idle_off" : "thermostat.tip.mode." + mode.name().toLowerCase(Locale.ROOT);
        });
        ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermostat.tip.reading",
                ThermostatDial.format(actualC, fahrenheit), ThermostatDial.format(setpointC, fahrenheit));
        if (room.open()) {
            ThermalTooltip.problem(tooltip, "climate.tip.open_space");
        }
        if (shortfall == SHORT_RADIATORS) {
            ThermalTooltip.problem(tooltip, "thermostat.tip.short_radiators");
        } else if (shortfall == SHORT_STEAM) {
            ThermalTooltip.problem(tooltip, "thermostat.tip.short_steam");
        }
        if (!isPlayerSneaking) {
            shortFooter(tooltip);
            return true;
        }
        if (thermometerPeers + thermostatPeers > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.CALM, "thermostat.tip.sensors",
                    ThermostatDial.format(averageC, fahrenheit), thermostatPeers + thermometerPeers + 1);
        }
        addNetworkLine(tooltip);
        if (mode == Mode.HEATING) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermostat.tip.ceiling_venters");
        }
        room.addGoggleLines(tooltip, false);
        addDetailLeakLines(tooltip, true);
        return true;
    }

    /**
     * The end of the short readout: one headline when heat drains to the outside (it says to sneak), otherwise the plain
     * "hold Sneak for details". Everything else (sensors, network, the room, doors, sealed spills) waits behind sneak.
     */
    private void shortFooter(List<Component> tooltip) {
        if (RoomEscapes.anyOutside(escapes) || room.majorLeak()) {
            ThermalTooltip.line(tooltip, ThermalTooltip.WARM, "thermostat.tip.leaks_sneak");
        } else {
            ThermalTooltip.sneakHint(tooltip);
        }
    }

    /** The sneak view's air lines: a door in its grace, a room still catching up, where the air gets out. */
    private void addDetailLeakLines(List<Component> tooltip, boolean roomLines) {
        if (doorGraceSecs > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermostat.tip.door_grace", doorGraceSecs);
        } else if (mixPercent < 100) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermostat.tip.mixing", mixPercent + "%");
        }
        addEscapeLines(tooltip);
        if (roomLines) {
            room.addLeakLines(tooltip);
        }
        if (rescanSecs > 0) {
            ThermalTooltip.line(tooltip, ThermalTooltip.HINT, "thermostat.tip.recheck", rescanSecs);
        }
    }

    /** The rooms joined through closed doors, and how many read off the setting. */
    private void addNetworkLine(List<Component> tooltip) {
        if (networkRooms <= 1) {
            return;
        }
        boolean off = roomsCold + roomsWarm > 0;
        ThermalTooltip.line(tooltip, off ? ThermalTooltip.WARM : ThermalTooltip.CALM,
                off ? "thermostat.tip.network_off" : "thermostat.tip.network", networkRooms, roomsCold, roomsWarm);
    }

    /** Heat (or cold) leaving the room: red to the outside, yellow into a sealed room next door. */
    private void addEscapeLines(List<Component> tooltip) {
        boolean cold = mode == Mode.COOLING || (mode != Mode.HEATING && !Float.isNaN(averageC) && !Float.isNaN(naturalC) && averageC < naturalC);
        for (RoomEscapes.Escape escape : escapes) {
            String key = escape.langKey(!cold);
            if (escape.destination() == RoomEscapes.Destination.OUTSIDE) {
                ThermalTooltip.problem(tooltip, key, escape.size());
            } else {
                ThermalTooltip.line(tooltip, ChatFormatting.YELLOW, key, escape.size());
            }
        }
    }

    // --- NBT ---

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("On", on);
        tag.putFloat("SetpointC", setpointC);
        tag.putBoolean("Fahrenheit", fahrenheit);
        tag.putLong("Stamp", stamp);
        long[] anchors = new long[zone.size()];
        for (int i = 0; i < anchors.length; i++) {
            anchors[i] = zone.get(i).asLong();
        }
        tag.putLongArray("Zone", anchors);
        tag.putString("Label", label);
        tag.putBoolean("Thermometer", thermometer);
        tag.putBoolean("IgnoreNetworkDoors", ignoreNetworkDoors);
        tag.putBoolean("AutoDoors", autoDoors);
        tag.putString("Particles", particles.name());
        if (clientPacket) {
            tag.putInt("NetworkRooms", networkRooms);
            tag.putInt("RoomsCold", roomsCold);
            tag.putInt("RoomsWarm", roomsWarm);
            tag.putBoolean("Leader", leader);
            tag.putByte("DoorGrace", (byte) Mth.clamp(doorGraceSecs, 0, 127));
            tag.putByte("Mix", (byte) Mth.clamp(mixPercent, 0, 100));
            tag.putByte("Recheck", (byte) Mth.clamp(rescanSecs, 0, 127));
            tag.putFloat("Average", averageC);
            tag.putInt("ThermostatPeers", thermostatPeers);
            tag.putInt("ThermometerPeers", thermometerPeers);
            tag.putInt("VentersNear", ventersNear);
            RoomEscapes.write(tag, escapes);
            tag.putByte("Mode", (byte) mode.ordinal());
            tag.putFloat("Actual", actualC);
            tag.putFloat("Natural", naturalC);
            tag.putInt("Heaters", heaters);
            tag.putInt("Motors", motors);
            tag.putInt("TurboUnits", turboUnits);
            tag.putInt("DoorsWatched", doorsWatched);
            tag.putInt("DoorCloseSecs", doorCloseSecs);
            tag.putInt("TurboVenters", turboVenters);
            tag.putInt("MotorsOn", motorsOn);
            tag.putInt("Peers", peers);
            tag.putFloat("Throttle", throttle);
            tag.putFloat("Steam", steam);
            tag.putFloat("SU", su);
            tag.putFloat("Watts", watts);
            tag.putFloat("MaxWatts", maxWatts);
            tag.putFloat("Efficiency", efficiency);
            tag.putFloat("Effort", effort);
            tag.putByte("Shortfall", (byte) shortfall);
            room.write(tag);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("On")) {
            on = tag.getBoolean("On");
            setpointC = tag.getFloat("SetpointC");
            fahrenheit = tag.getBoolean("Fahrenheit");
            stamp = tag.getLong("Stamp");
        }
        if (tag.contains("Zone")) {
            zone.clear();
            for (long anchor : tag.getLongArray("Zone")) {
                if (zone.size() < ThermostatZones.MAX_ZONE_ROOMS) {
                    zone.add(BlockPos.of(anchor));
                }
            }
        }
        label = tag.getString("Label");
        thermometer = tag.getBoolean("Thermometer");
        ignoreNetworkDoors = !tag.contains("IgnoreNetworkDoors") || tag.getBoolean("IgnoreNetworkDoors");
        autoDoors = !tag.contains("AutoDoors") || tag.getBoolean("AutoDoors");
        RoomParticles savedParticles = RoomParticles.byName(tag.getString("Particles"));
        particles = savedParticles == null ? RoomParticles.FULL : savedParticles;
        if (clientPacket) {
            networkRooms = Math.max(1, tag.getInt("NetworkRooms"));
            roomsCold = tag.getInt("RoomsCold");
            roomsWarm = tag.getInt("RoomsWarm");
            leader = tag.getBoolean("Leader");
            doorGraceSecs = tag.getByte("DoorGrace");
            mixPercent = tag.contains("Mix") ? tag.getByte("Mix") : 100;
            rescanSecs = tag.getByte("Recheck");
        }
        if (clientPacket) {
            Mode[] modes = Mode.values();
            mode = modes[Mth.clamp(tag.getByte("Mode"), 0, modes.length - 1)];
            actualC = tag.getFloat("Actual");
            naturalC = tag.getFloat("Natural");
            heaters = tag.getInt("Heaters");
            motors = tag.getInt("Motors");
            turboUnits = tag.getInt("TurboUnits");
            doorsWatched = tag.getInt("DoorsWatched");
            doorCloseSecs = tag.getInt("DoorCloseSecs");
            turboVenters = tag.getInt("TurboVenters");
            motorsOn = tag.getInt("MotorsOn");
            peers = tag.getInt("Peers");
            throttle = tag.getFloat("Throttle");
            steam = tag.getFloat("Steam");
            su = tag.getFloat("SU");
            watts = tag.getFloat("Watts");
            maxWatts = tag.getFloat("MaxWatts");
            efficiency = tag.getFloat("Efficiency");
            effort = tag.getFloat("Effort");
            shortfall = tag.getByte("Shortfall");
            room = RoomReadout.read(tag);
            averageC = tag.contains("Average") ? tag.getFloat("Average") : Float.NaN;
            thermostatPeers = tag.getInt("ThermostatPeers");
            thermometerPeers = tag.getInt("ThermometerPeers");
            ventersNear = tag.getInt("VentersNear");
            escapes = RoomEscapes.read(tag);
        }
    }

    /** The block entity at {@code pos} if it is a thermostat. */
    @Nullable
    public static ThermostatBlockEntity at(@Nullable BlockEntity be) {
        return be instanceof ThermostatBlockEntity t ? t : null;
    }
}
