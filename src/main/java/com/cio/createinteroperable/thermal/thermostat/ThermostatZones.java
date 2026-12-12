package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.thermal.climate.ClimateDevice;
import com.cio.createinteroperable.thermal.climate.ClimateRoom;
import com.cio.createinteroperable.thermal.climate.RoomClimates;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.cio.createinteroperable.thermal.aircon.AirconVenterBlockEntity;
import com.cio.createinteroperable.thermal.climate.RoomDemand;
import com.cio.createinteroperable.thermal.steam.SteamHearth;

/**
 * Thermostat <b>zones</b>: the set of rooms (spaces) one thermostat runs. A zone is the thermostat's own room plus the
 * rooms its player joined on the panel's map, each remembered by one cell inside it ({@link ThermostatBlockEntity}'s
 * zone anchors, shared by the control thermostats of its own room). A room is in one zone at most:
 * <ul>
 *   <li>a room with a control thermostat of its own is that thermostat's, and can't be joined to another zone;</li>
 *   <li>otherwise it belongs to the zone whose anchor falls in it (the lowest-placed claimer, should two ever claim it);</li>
 *   <li>a passive space (no devices: a hallway nobody heats) has nothing to run and is never joined.</li>
 * </ul>
 * Doors don't join anything: an apartment's rooms form one zone because the player joined them, and the stairwell
 * past its front door stays out (its own zone, or none). Server side only.
 */
public final class ThermostatZones {
    /** Rooms one zone spans at most (its own room included). */
    public static final int MAX_ZONE_ROOMS = 12;

    private ThermostatZones() {
    }

    /** The control thermostats hanging in {@code room} (not thermometers, not removed). */
    public static List<ThermostatBlockEntity> controlsIn(ClimateRoom room) {
        List<ThermostatBlockEntity> list = new ArrayList<>(1);
        for (ClimateDevice device : room.devices()) {
            if (device instanceof ThermostatBlockEntity t && !t.isRemoved() && !t.isThermometer()) {
                list.add(t);
            }
        }
        return list;
    }

    @Nullable
    private static ThermostatBlockEntity lowest(List<ThermostatBlockEntity> list) {
        ThermostatBlockEntity best = null;
        for (ThermostatBlockEntity t : list) {
            if (best == null || t.getBlockPos().asLong() < best.getBlockPos().asLong()) {
                best = t;
            }
        }
        return best;
    }

    /**
     * The control thermostat whose zone {@code room} is in: one hanging in it (the lowest-placed), else the
     * lowest-placed one whose zone anchors fall in it; null when nobody runs it.
     */
    @Nullable
    public static ThermostatBlockEntity ownerOf(ServerLevel level, ClimateRoom room) {
        ThermostatBlockEntity own = lowest(controlsIn(room));
        if (own != null) {
            return own;
        }
        if (room.isPassive()) {
            return null;
        }
        List<ThermostatBlockEntity> claimers = new ArrayList<>(1);
        for (ClimateRoom other : RoomClimates.rooms(level)) {
            if (other == room || other.isRemoved()) {
                continue;
            }
            for (ThermostatBlockEntity t : controlsIn(other)) {
                for (BlockPos anchor : t.zoneAnchors()) {
                    if (RoomClimates.roomAt(level, anchor) == room) {
                        claimers.add(t);
                        break;
                    }
                }
            }
        }
        return lowest(claimers);
    }

    /** Whether {@code owner} runs {@code room}: it is the room's owner, or a control thermostat of the owner's own room. */
    private static boolean runs(ServerLevel level, ClimateRoom home, ClimateRoom room) {
        ThermostatBlockEntity owner = ownerOf(level, room);
        return owner != null && RoomClimates.roomOf(level, owner) == home;
    }

    /**
     * The zone of a control thermostat whose own room is {@code home}: {@code home} first, then each room one of its
     * anchors falls in that it (or a thermostat beside it) owns. At most {@link #MAX_ZONE_ROOMS}.
     */
    public static List<ClimateRoom> zoneOf(ServerLevel level, ThermostatBlockEntity thermostat, ClimateRoom home) {
        List<ClimateRoom> out = new ArrayList<>();
        out.add(home);
        for (BlockPos anchor : thermostat.zoneAnchors()) {
            if (out.size() >= MAX_ZONE_ROOMS) {
                break;
            }
            ClimateRoom room = RoomClimates.roomAt(level, anchor);
            if (room == null || room.isRemoved() || room.isPassive() || out.contains(room)) {
                continue;
            }
            if (runs(level, home, room)) {
                out.add(room);
            }
        }
        return out;
    }

    /**
     * The zone {@code device}'s room is in, for any thermostat or thermometer: a control thermostat's own zone; a
     * thermometer's, the zone of whoever runs its room (just its own room when nobody does).
     */
    public static List<ClimateRoom> zoneFor(ServerLevel level, ThermostatBlockEntity device, ClimateRoom current) {
        if (!device.isThermometer()) {
            return zoneOf(level, device, current);
        }
        ThermostatBlockEntity owner = ownerOf(level, current);
        ClimateRoom home = owner == null ? null : RoomClimates.roomOf(level, owner);
        return home == null ? List.of(current) : zoneOf(level, owner, home);
    }

    /** Rooms a floor plan shows at most, and how many doors deep it looks from the zone. */
    private static final int MAP_ROOMS = 16, MAP_DOOR_DEPTH = 3, MAP_LEAKS = 512;

    /**
     * The floor plan for {@code thermostat}'s MAP tab: its zone, and the spaces its doors lead to (a few doors deep),
     * with what each is to this thermostat, their doors and their climate devices. Null when it has no room yet.
     */
    @Nullable
    public static ThermostatMapPacket buildMap(ServerLevel level, ThermostatBlockEntity thermostat, String notice) {
        ClimateRoom home = RoomClimates.roomOf(level, thermostat);
        if (home == null) {
            return null;
        }
        List<ClimateRoom> zone = zoneFor(level, thermostat, home);
        // Breadth-first from the zone out through the doors.
        List<ClimateRoom> shown = new ArrayList<>(zone);
        List<Integer> depth = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            depth.add(0);
        }
        for (int i = 0; i < shown.size() && shown.size() < MAP_ROOMS; i++) {
            if (depth.get(i) >= MAP_DOOR_DEPTH) {
                continue;
            }
            for (ClimateRoom.DoorLink link : shown.get(i).links()) {
                ClimateRoom far = link.farRoom();
                if (far != null && !far.isRemoved() && !shown.contains(far) && shown.size() < MAP_ROOMS) {
                    shown.add(far);
                    depth.add(depth.get(i) + 1);
                }
            }
        }
        List<ThermostatMapPacket.Room> rooms = new ArrayList<>();
        java.util.Map<BlockPos, ThermostatMapPacket.Door> doors = new java.util.LinkedHashMap<>();
        List<ThermostatMapPacket.Device> devices = new ArrayList<>();
        for (ClimateRoom room : shown) {
            ThermostatMapPacket.Kind kind;
            String owner = "";
            if (room == home) {
                kind = ThermostatMapPacket.Kind.HOME;
            } else if (zone.contains(room)) {
                kind = ThermostatMapPacket.Kind.ZONE;
            } else {
                ThermostatBlockEntity other = ownerOf(level, room);
                if (other != null) {
                    kind = ThermostatMapPacket.Kind.OTHER;
                    owner = other.displayName();
                } else {
                    kind = room.isPassive() ? ThermostatMapPacket.Kind.PASSIVE : ThermostatMapPacket.Kind.FREE;
                }
            }
            var b = room.bounds();
            BlockPos min = BlockPos.containing(b.minX, b.minY, b.minZ);
            int sx = (int) Math.round(b.maxX - b.minX), sy = (int) Math.round(b.maxY - b.minY), sz = (int) Math.round(b.maxZ - b.minZ);
            if (sx <= 0 || sy <= 0 || sz <= 0 || (long) sx * sy * sz > 250_000) {
                continue;
            }
            rooms.add(new ThermostatMapPacket.Room(kind, owner, room.airBlocks(), (float) room.temperatureC(), min, sx, sy, sz,
                    ThermostatMapPacket.Room.pack(room.cells(), min, sx, sz)));
            for (ClimateRoom.DoorLink link : room.links()) {
                ThermostatMapPacket.DoorState state = link.isFlowing() ? ThermostatMapPacket.DoorState.FLOWING
                        : link.isOpen() ? ThermostatMapPacket.DoorState.GRACE : ThermostatMapPacket.DoorState.SHUT;
                doors.merge(link.door(), new ThermostatMapPacket.Door(link.door(), state),
                        (a, c) -> a.state().ordinal() >= c.state().ordinal() ? a : c);
            }
            for (ClimateDevice device : room.devices()) {
                if (device.isRemoved()) {
                    continue;
                }
                ThermostatMapPacket.DeviceType type = device instanceof ThermostatBlockEntity t
                        ? (t.isThermometer() ? ThermostatMapPacket.DeviceType.THERMOMETER : ThermostatMapPacket.DeviceType.THERMOSTAT)
                        : device instanceof AirconVenterBlockEntity ? ThermostatMapPacket.DeviceType.VENTER
                        : device instanceof SteamHearth ? ThermostatMapPacket.DeviceType.HEARTH
                        : ThermostatMapPacket.DeviceType.OTHER;
                devices.add(new ThermostatMapPacket.Device(device.climateAnchor().immutable(), type));
            }
        }
        // Where the zone's own rooms leak, cell by cell (what the map marks and the in-world overlay draws).
        List<ThermostatMapPacket.Leak> leaks = new ArrayList<>();
        for (ClimateRoom room : zone) {
            for (com.cio.createinteroperable.thermal.climate.RoomScan.Leak leak : room.leaks()) {
                if (leaks.size() >= MAP_LEAKS) {
                    break;
                }
                leaks.add(new ThermostatMapPacket.Leak(leak.cell(), leak.from() == null ? -1 : leak.from().get3DDataValue(),
                        leak.kind() == com.cio.createinteroperable.thermal.climate.RoomScan.Kind.SKY));
            }
        }
        return new ThermostatMapPacket(thermostat.getBlockPos(), rooms, new ArrayList<>(doors.values()), devices, leaks,
                analyse(level, thermostat, home, zone), notice);
    }

    /**
     * The numbers behind the EFFICIENCY tab's advice: the zone's volume and load (heated and cooled, the share that
     * leaks), what holding the target takes (each room's model hold at its own temperature, and what its controller has
     * learned on top), its open venters and Steam Hearths, and every HVAC unit feeding its venters with this zone's share
     * of it (a unit feeding three zones' venters gives each its venters' share).
     */
    private static ThermostatMapPacket.Analysis analyse(ServerLevel level, ThermostatBlockEntity thermostat, ClimateRoom home,
                                                       List<ClimateRoom> zone) {
        float target = thermostat.getSetpointC();
        double outside = home.naturalC();
        if (!Double.isFinite(outside) || !Float.isFinite(target)) {
            return ThermostatMapPacket.Analysis.NONE;
        }
        int volume = 0, venters = 0;
        double loadHeat = 0, loadCool = 0, leakHeat = 0, leakCool = 0, hold = 0, trim = 0, hearths = 0, tauSum = 0;
        java.util.Map<AirconMotorUnit, Integer> zoneVenters = new java.util.IdentityHashMap<>();
        for (ClimateRoom room : zone) {
            int air = room.airBlocks();
            volume += air;
            double airLoad = room.airLoadBlocks() * com.cio.createinteroperable.thermal.climate.ClimateBalance.blockLoss();
            loadHeat += room.loadPerC(true);
            loadCool += room.loadPerC(false);
            leakHeat += Math.max(0, room.loadPerC(true) - airLoad);
            leakCool += Math.max(0, room.loadPerC(false) - airLoad);
            hold += RoomDemand.plan(room, target, room.temperatureC(), true).holdHU();
            trim += room.trimHU();
            tauSum += room.responseTicks() * air;
            for (ClimateDevice device : room.devices()) {
                if (device.isRemoved()) {
                    continue;
                }
                if (device instanceof SteamHearth hearth) {
                    hearths += Math.max(0, hearth.maxHeatHU());
                } else if (device instanceof AirconVenterBlockEntity venter && venter.canMeter()) {
                    venters++;
                    for (BlockPos motor : venter.feedingMotors()) {
                        if (level.isLoaded(motor) && level.getBlockEntity(motor) instanceof AirconMotorBottomInfo info) {
                            zoneVenters.merge(info.unit(), 1, Integer::sum);
                        }
                    }
                }
            }
        }
        List<ThermostatMapPacket.Unit> units = new ArrayList<>();
        for (java.util.Map.Entry<AirconMotorUnit, Integer> entry : zoneVenters.entrySet()) {
            AirconMotorUnit unit = entry.getKey();
            float share = Math.min(1f, entry.getValue() / (float) Math.max(1, unit.getFedVenterCount()));
            units.add(new ThermostatMapPacket.Unit(unit.tier(), unit.motorCount(), unit.valveCount(), unit.maxHU(),
                    unit.canHeat() ? unit.pumpHeatHU() : 0f, unit.auxHeatHU(), unit.maxWatts(), share));
        }
        float reading = Float.isFinite(thermostat.averageC()) ? thermostat.averageC() : (float) home.temperatureC();
        return new ThermostatMapPacket.Analysis((float) outside, target, reading, volume, (float) loadHeat, (float) loadCool,
                (float) leakHeat, (float) leakCool, (float) hold, (float) trim, venters, (float) hearths,
                volume > 0 ? (int) Math.round(tauSum / volume) : 0, units);
    }

    /** Why {@code room} can't be joined to the zone of a thermostat in {@code home}, as a lang key; null when it can. */
    @Nullable
    public static String joinRefusal(ServerLevel level, ClimateRoom home, ClimateRoom room, int zoneSize) {
        if (room == home) {
            return "thermostat.zone.refuse.home";
        }
        if (room.isPassive()) {
            return "thermostat.zone.refuse.passive";
        }
        if (!controlsIn(room).isEmpty()) {
            return "thermostat.zone.refuse.own_thermostat";
        }
        ThermostatBlockEntity owner = ownerOf(level, room);
        if (owner != null && RoomClimates.roomOf(level, owner) != home) {
            return "thermostat.zone.refuse.taken";
        }
        if (zoneSize >= MAX_ZONE_ROOMS) {
            return "thermostat.zone.refuse.full";
        }
        return null;
    }
}
