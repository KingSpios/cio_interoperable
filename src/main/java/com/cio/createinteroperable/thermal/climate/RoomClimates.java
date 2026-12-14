package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.thermal.TemperatureMods;
import com.cio.createinteroperable.thermal.coldsweat.ColdSweatWorldTemp;
import com.cio.createinteroperable.thermal.lso.LsoWorldTemp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every {@link ClimateRoom} of every server level, and the per-level tick that runs them.
 *
 * <p>A {@link ClimateDevice} calls {@link #report} every server tick with its HU/t. The first report places it: in
 * the room whose cells already hold its anchor, or in a fresh flood fill (which joins an existing room it touches).
 * Every {@link ClimateBalance#RESCAN_TICKS}, stretching to {@link ClimateBalance#RESCAN_MAX_TICKS} while nothing changes, a room re-floods from all its members' blocks: rooms that now touch merge,
 * a member left outside (a wall built between) drops out and gets its own room on its next report. Doors never reshape
 * a room: each is a {@link ClimateRoom.DoorLink} watched every step, and an open one onto a space nobody tracks starts a
 * passive room there (no devices, kept {@link ClimateBalance#PASSIVE_KEEP_TICKS} after its last open door). Every
 * {@link ClimateBalance#STEP_TICKS} each room's temperature steps and, with Cold Sweat, its effects reapply.</p>
 *
 * <p>Ticked by {@link RoomClimateEvents}. Server thread only. {@link #offsetCAt} answers {@code 0} for a client level.</p>
 */
public final class RoomClimates {
    private static final Map<Level, LevelRooms> LEVELS = new WeakHashMap<>();
    /** Set while CIO reads the outside temperature, so the ambient mixin leaves its own rooms out. */
    private static final ThreadLocal<Boolean> READING_NATURAL = ThreadLocal.withInitial(() -> false);
    /** Rooms this far from every player spawn no air particles (sent particles only reach 32 blocks). */
    private static final double PARTICLE_VIEW_BLOCKS = 40.0;
    private static final int INDOOR_SAMPLES = 3;

    private static final class LevelRooms {
        final List<ClimateRoom> rooms = new ArrayList<>();
        final Map<BlockPos, ClimateRoom> cellIndex = new HashMap<>();
        final Map<ClimateDevice, ClimateRoom> deviceRoom = new IdentityHashMap<>();
        /** Floor openings known to lead into a huge space (a cave), so they aren't scanned again for a while. */
        final RoomScan.KnownHuge knownHuge = new RoomScan.KnownHuge();
        /** The step that last flooded a passive space: one a step, so many doors opening at once don't spike a tick. */
        long passiveScanTick = Long.MIN_VALUE;
        /** What device surfaces add at each position asked about this step: same block, same answer until the next step. */
        final Map<BlockPos, Double> surfaceCache = new ConcurrentHashMap<>();
        /**
         * Devices that just left a room (a door shut between) and the offset that room had: the room they start next
         * keeps it, so shutting a door never resets the far side to the outside temperature.
         */
        final Map<ClimateDevice, Double> inheritedOffset = new IdentityHashMap<>();
        /** The rooms' temperatures kept with the world, and the saved ones no room has taken back yet. */
        @Nullable
        RoomClimateSave save;
        final Map<Long, Float> pending = new HashMap<>();
    }

    /** How often the rooms' temperatures are copied into the world's save, ticks. */
    private static final int SAVE_EVERY_TICKS = 100;
    /** Cells stored per room (its devices' anchors, a passive space's seed). */
    private static final int SAVED_CELLS_PER_ROOM = 8;

    private static LevelRooms newLevelRooms(ServerLevel level) {
        LevelRooms rooms = new LevelRooms();
        try {
            rooms.save = level.getDataStorage().computeIfAbsent(RoomClimateSave.factory(), RoomClimateSave.NAME);
            rooms.pending.putAll(rooms.save.offsets);
        } catch (RuntimeException unreadable) {
            rooms.save = null; // a broken save never stops the rooms working; they just start at the outside temperature
        }
        return rooms;
    }

    /** A room that just formed takes back the temperature it had when the world was saved (any saved cell inside it). */
    private static void restore(LevelRooms rooms, ClimateRoom room) {
        if (rooms.pending.isEmpty()) {
            return;
        }
        Float found = null;
        var it = rooms.pending.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (room.cells.contains(BlockPos.of(entry.getKey()))) {
                if (found == null) {
                    found = entry.getValue();
                }
                it.remove();
            }
        }
        if (found != null && Float.isFinite(found)) {
            room.offsetC = found;
        }
    }

    /** Copies every room's temperature into the world's save, keeping saved rooms that haven't formed again yet. */
    private static void persist(LevelRooms rooms) {
        if (rooms.save == null) {
            return;
        }
        Map<Long, Float> next = new HashMap<>(rooms.pending);
        for (ClimateRoom room : rooms.rooms) {
            if (room.removed || !Double.isFinite(room.offsetC) || next.size() >= RoomClimateSave.MAX_ENTRIES) {
                continue;
            }
            float offset = (float) room.offsetC;
            int n = 0;
            for (ClimateDevice device : room.members.keySet()) {
                if (n++ >= SAVED_CELLS_PER_ROOM) {
                    break;
                }
                next.put(device.climateAnchor().asLong(), offset);
            }
            for (BlockPos seed : room.passiveSeeds) {
                next.put(seed.asLong(), offset);
            }
        }
        rooms.save.replace(next);
    }

    private RoomClimates() {
    }

    /**
     * Records that {@code device} adds {@code hu} HU/t (negative = cooling) to its room this tick.
     *
     * @return the device's room (never null).
     */
    public static ClimateRoom report(ServerLevel level, ClimateDevice device, double hu) {
        LevelRooms rooms = LEVELS.computeIfAbsent(level, l -> newLevelRooms(level));
        ClimateRoom room = rooms.deviceRoom.get(device);
        if (room == null || room.removed || !room.members.containsKey(device)) {
            room = place(level, rooms, device);
            rooms.deviceRoom.put(device, room);
        }
        ClimateRoom.Member member = room.members.computeIfAbsent(device, d -> new ClimateRoom.Member());
        member.hu = Double.isFinite(hu) ? hu : 0.0;
        member.lastReport = level.getGameTime();
        return room;
    }

    /** Asks {@code device}'s room to re-flood on its next step (the device's blocks changed). No-op client side. */
    public static void requestRescan(Level level, ClimateDevice device) {
        ClimateRoom room = roomOf(level, device);
        if (room != null) {
            room.rescanRequested = true;
        }
    }

    /** The room {@code device} reported into, or null (not yet placed, or a client level). */
    @Nullable
    public static ClimateRoom roomOf(Level level, ClimateDevice device) {
        if (level.isClientSide()) {
            return null;
        }
        LevelRooms rooms = LEVELS.get(level);
        ClimateRoom room = rooms == null ? null : rooms.deviceRoom.get(device);
        return room == null || room.removed ? null : room;
    }

    /**
     * {@code start} and the rooms joined to it through doors: two rooms whose scans both stopped at the same door,
     * trapdoor or gate block are neighbours (each room keeps the openable blocks on its edge). Only active rooms (with
     * climate devices) take part; passive hallways never do. Breadth-first, at most {@code max} rooms, {@code start}
     * first. Server side.
     */
    public static List<ClimateRoom> network(Level level, ClimateRoom start, int max) {
        LevelRooms rooms = level.isClientSide() ? null : LEVELS.get(level);
        if (rooms == null || start == null) {
            return start == null ? List.of() : List.of(start);
        }
        Map<BlockPos, List<ClimateRoom>> byPlug = new HashMap<>();
        for (ClimateRoom room : rooms.rooms) {
            if (room.removed || room.isPassive()) {
                continue; // a passive hallway is nobody's to run
            }
            for (BlockPos plug : room.links.keySet()) {
                byPlug.computeIfAbsent(plug, p -> new ArrayList<>(2)).add(room);
            }
        }
        List<ClimateRoom> out = new ArrayList<>();
        java.util.Set<ClimateRoom> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        java.util.ArrayDeque<ClimateRoom> queue = new java.util.ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty() && out.size() < max) {
            ClimateRoom room = queue.poll();
            out.add(room);
            for (BlockPos plug : room.links.keySet()) {
                for (ClimateRoom other : byPlug.getOrDefault(plug, List.of())) {
                    if (seen.add(other)) {
                        queue.add(other);
                    }
                }
            }
        }
        return out;
    }

    /** The room holding {@code pos} (or the cell above it), or null. */
    @Nullable
    public static ClimateRoom roomAt(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return null;
        }
        LevelRooms rooms = LEVELS.get(level);
        if (rooms == null) {
            return null;
        }
        ClimateRoom room = rooms.cellIndex.get(pos);
        return room != null ? room : rooms.cellIndex.get(pos.above());
    }

    /**
     * Degrees C CIO's rooms and device surfaces add at {@code pos} (negative = colder). What the Cold Sweat ambient
     * mixin adds to every position reading; 0 while CIO is reading the natural temperature itself.
     */
    public static double offsetCAt(Level level, BlockPos pos) {
        if (level.isClientSide() || READING_NATURAL.get()) {
            return 0.0;
        }
        LevelRooms rooms = LEVELS.get(level);
        if (rooms == null) {
            return 0.0;
        }
        try {
            ClimateRoom room = rooms.cellIndex.get(pos);
            double offset = room != null ? room.offsetAtC(pos.getY()) : 0.0;
            return offset + surfaceOffsetC(rooms, pos);
        } catch (RuntimeException concurrent) {
            // A reading from another thread while the server rebuilt the index: skip this once.
            return 0.0;
        }
    }

    /**
     * {@link #offsetCAt} for something standing with its feet at {@code feet} (its head cell counts as inside too): the
     * room as its thermostats read it ({@link ClimateRoom#feltOffsetC}), not the stratified layer at the feet, so a
     * player and an LSO thermometer in the room get the thermostat's temperature.
     */
    public static double offsetCAtFeet(Level level, BlockPos feet) {
        if (level.isClientSide() || READING_NATURAL.get()) {
            return 0.0;
        }
        LevelRooms rooms = LEVELS.get(level);
        if (rooms == null) {
            return 0.0;
        }
        ClimateRoom room = rooms.cellIndex.get(feet);
        if (room == null) {
            room = rooms.cellIndex.get(feet.above());
        }
        return (room != null ? room.feltOffsetC() : 0.0) + surfaceOffsetC(rooms, feet);
    }

    /** What device surfaces alone add at {@code pos}, C. */
    static double surfaceOffsetCAt(ServerLevel level, BlockPos pos) {
        LevelRooms rooms = LEVELS.get(level);
        return rooms == null ? 0.0 : surfaceOffsetC(rooms, pos);
    }

    /** The rooms of {@code level} right now. */
    static List<ClimateRoom> roomsOf(ServerLevel level) {
        LevelRooms rooms = LEVELS.get(level);
        return rooms == null ? List.of() : rooms.rooms;
    }

    /** A read-only view of {@code level}'s rooms (active and passive), server side. */
    public static List<ClimateRoom> rooms(ServerLevel level) {
        return java.util.Collections.unmodifiableList(roomsOf(level));
    }

    private static double surfaceOffsetC(LevelRooms rooms, BlockPos pos) {
        if (rooms.deviceRoom.isEmpty()) {
            return 0.0;
        }
        Double known = rooms.surfaceCache.get(pos);
        if (known != null) {
            return known;
        }
        double sum = 0.0;
        for (ClimateDevice device : rooms.deviceRoom.keySet()) {
            if (!device.isRemoved()) {
                sum += device.surfaceOffsetC(pos);
            }
        }
        rooms.surfaceCache.put(pos.immutable(), sum);
        return sum;
    }

    /** A block changed at {@code pos}: any room it is in or touches should look again. Driven by {@link RoomClimateEvents}. */
    static void noteBlockChange(LevelAccessor level, BlockPos pos) {
        LevelRooms rooms = level instanceof Level real ? LEVELS.get(real) : null;
        if (rooms == null || rooms.rooms.isEmpty()) {
            return;
        }
        ClimateRoom room = rooms.cellIndex.get(pos);
        if (room != null) {
            room.blockChanged = true;
        }
        for (Direction direction : Direction.values()) {
            room = rooms.cellIndex.get(pos.relative(direction));
            if (room != null) {
                room.blockChanged = true;
            }
        }
    }

    /**
     * Whether {@code pos} counts as freezing for a heater's look. Heaters ask every tick, so with a temperature mod this
     * reads the heater's room, which is already known, instead of asking the mod.
     */
    public static boolean isFreezingAt(Level level, BlockPos pos) {
        boolean lso = TemperatureMods.usingLegendarySurvival();
        if (lso || TemperatureMods.usingColdSweat()) {
            ClimateRoom room = roomAt(level, pos);
            if (room != null && !Double.isNaN(room.naturalC)) {
                double temperature = room.temperatureC();
                return lso ? LsoWorldTemp.isFreezingC(temperature) : temperature < 0;
            }
        }
        return level.getBiome(pos).value().getBaseTemperature() < 0f;
    }

    /** The seeds of {@code devices} the room must not spread out of ({@link ClimateDevice#climateSeedSpreads}). */
    private static Set<BlockPos> closedSeeds(Collection<ClimateDevice> devices) {
        Set<BlockPos> closed = new HashSet<>();
        for (ClimateDevice device : devices) {
            for (BlockPos seed : device.climateSeeds()) {
                if (!device.climateSeedSpreads(seed)) {
                    closed.add(seed.immutable());
                }
            }
        }
        return closed;
    }

    private static RoomScan.Result scanRoom(ServerLevel level, Collection<BlockPos> seeds, Set<BlockPos> closed,
                                            RoomScan.KnownHuge knownHuge) {
        return RoomScan.scan(level, seeds, closed, knownHuge,
                TemperatureMods.usingLegendarySurvival() ? LsoWorldTemp.newSourceProbe()
                        : TemperatureMods.usingColdSweat() ? ColdSweatWorldTemp.newSourceProbe() : null);
    }

    /**
     * The outside / natural temperature at {@code pos}, C: the temperature mod's reading without CIO's rooms and
     * without block heat (both mods read the same way: block heat is {@link ClimateRoom#indoorC}), else the biome's.
     */
    public static double naturalTemperatureC(ServerLevel level, BlockPos pos) {
        boolean lso = TemperatureMods.usingLegendarySurvival();
        // The mods read blocks around pos (LSO's shelter check): never hand them an unloaded one. The biome read below
        // doesn't load chunks.
        if ((lso || TemperatureMods.usingColdSweat()) && level.isLoaded(pos)) {
            READING_NATURAL.set(true);
            try {
                return lso ? LsoWorldTemp.outsideTemperatureC(level, pos) : ColdSweatWorldTemp.outsideTemperatureC(level, pos);
            } catch (RuntimeException | LinkageError unreadable) {
                // fall through to the biome
            } finally {
                READING_NATURAL.set(false);
            }
        }
        return level.getBiome(pos).value().getBaseTemperature() * 13.65f + 7.1f;
    }

    // --- placing ---

    private static ClimateRoom place(ServerLevel level, LevelRooms rooms, ClimateDevice device) {
        Double inherited = rooms.inheritedOffset.remove(device);
        ClimateRoom existing = rooms.cellIndex.get(device.climateAnchor());
        if (existing != null) {
            existing.rescanRequested = true;
            return existing;
        }
        RoomScan.Result scan = scanRoom(level, device.climateSeeds(), closedSeeds(List.of(device)), rooms.knownHuge);
        for (BlockPos cell : scan.cells()) {
            ClimateRoom touching = rooms.cellIndex.get(cell);
            if (touching != null) {
                touching.rescanRequested = true;
                return touching;
            }
        }
        ClimateRoom room = new ClimateRoom();
        room.members.put(device, new ClimateRoom.Member());
        apply(level, rooms, room, scan, level.getGameTime());
        room.settleLeaks();
        restore(rooms, room);
        if (inherited != null && Double.isFinite(inherited)) {
            // Split off a room it shared a moment ago: its air is still as warm or cold as that room was.
            room.offsetC = inherited;
        }
        room.naturalC = naturalTemperatureC(level, readingCell(level, room));
        room.naturalReadTick = level.getGameTime();
        rooms.rooms.add(room);
        return room;
    }

    private static void apply(ServerLevel level, LevelRooms rooms, ClimateRoom room, RoomScan.Result scan, long now) {
        boolean reshaped = !room.cells.equals(scan.cells());
        if (reshaped) {
            for (BlockPos cell : room.cells) {
                if (rooms.cellIndex.get(cell) == room) {
                    rooms.cellIndex.remove(cell);
                }
            }
            room.cellsVersion++;
            room.cells = scan.cells();
            room.cellList = List.copyOf(room.cells);
            for (BlockPos cell : room.cells) {
                rooms.cellIndex.put(cell, room);
            }
        }
        room.holes = scan.holes();
        room.leaks = scan.leaks();
        room.iceAndSnow = scan.iceAndSnow();
        room.waterSources = scan.waterSources();
        if (reshaped || !room.indoorSources.equals(scan.indoorSources())) {
            room.indoorSources = new HashMap<>(scan.indoorSources());
            room.indoorDirty = true;
        }
        room.blockChanged = false;
        // Each door on the edge is a link to the space past it; a door the room already had keeps its state.
        Map<BlockPos, ClimateRoom.DoorLink> links = new java.util.LinkedHashMap<>();
        for (BlockPos plug : scan.plugs()) {
            ClimateRoom.DoorLink link = room.links.get(plug);
            if (link == null) {
                link = new ClimateRoom.DoorLink(plug);
            }
            link.far = farSide(room.cells, plug);
            links.put(link.door, link);
        }
        room.links = links;
        room.bounds = scan.bounds();
        room.lastScanTick = now;
        room.rescanRequested = false;
        // The devices' own solid blocks are cells (the flood starts from them) but not air; open seed cells (a venter's
        // grille front) are air and stay counted.
        Set<BlockPos> deviceBlocks = new HashSet<>();
        for (ClimateDevice member : room.members.keySet()) {
            for (BlockPos seed : member.climateSeeds()) {
                if (room.cells.contains(seed) && level.isLoaded(seed) && !level.getBlockState(seed).isAir()) {
                    deviceBlocks.add(seed);
                }
            }
        }
        room.deviceBlocks = deviceBlocks.size();
        boolean wasOpen = room.open;
        room.open = isOpenSpace(level, room);
        if (room.open && !wasOpen) {
            room.offsetC = 0.0; // open air never held anything: no slow drift back from a value it can't have
        }
    }

    /**
     * Whether {@code room} is open space rather than a room: mostly holes ({@link ClimateBalance#OPEN_MIN_FACES}), or
     * every cell it starts from sees the sky and it is small beside its holes ({@link ClimateBalance#OPEN_SKY_AIR_PER_FACE}).
     * Passive spaces are never open: they have no devices to warn about.
     */
    private static boolean isOpenSpace(ServerLevel level, ClimateRoom room) {
        if (room.isPassive()) {
            return false;
        }
        int faces = room.leakFaces();
        int air = room.airBlocks();
        if (faces >= ClimateBalance.OPEN_MIN_FACES && faces > air) {
            return true;
        }
        if (faces == 0 || air > faces * ClimateBalance.OPEN_SKY_AIR_PER_FACE) {
            return false;
        }
        boolean anySeed = false;
        for (ClimateDevice device : room.members.keySet()) {
            for (BlockPos seed : device.climateSeeds()) {
                if (!device.climateSeedSpreads(seed) || !level.isLoaded(seed)) {
                    continue;
                }
                if (!RoomScan.seesSky(level, seed)) {
                    return false;
                }
                anySeed = true;
            }
        }
        return anySeed;
    }

    // --- ticking ---

    /** One server tick of {@code level}'s rooms; driven by {@link RoomClimateEvents}. */
    static void tickLevel(ServerLevel level) {
        LevelRooms rooms = LEVELS.get(level);
        long now = level.getGameTime();
        boolean coldSweat = TemperatureMods.usingColdSweat();
        if (rooms == null || rooms.rooms.isEmpty()) {
            if (coldSweat && now % ClimateBalance.STEP_TICKS == 0 && SpotWarmth.anyActive()) {
                // A steam leak with no room around: its warmth still reaches Cold Sweat through the one application.
                RoomClimateEffects.apply(level, List.of(), List.of());
            }
            return;
        }
        if (coldSweat) {
            for (ClimateRoom room : rooms.rooms) {
                RoomClimateEffects.tickParticles(level, room);
            }
        } else if (TemperatureMods.usingLegendarySurvival()) {
            for (ClimateRoom room : rooms.rooms) {
                RoomAirParticles.tick(level, room);
            }
        }
        runDueScans(level, rooms, now);
        if (now % ClimateBalance.STEP_TICKS != 0) {
            return;
        }
        rooms.surfaceCache.clear();
        rooms.inheritedOffset.keySet().removeIf(ClimateDevice::isRemoved);
        for (ClimateRoom room : new ArrayList<>(rooms.rooms)) {
            if (room.removed) {
                continue;
            }
            room.members.entrySet().removeIf(entry -> {
                boolean gone = entry.getKey().isRemoved()
                        || now - entry.getValue().lastReport > ClimateBalance.MEMBER_EXPIRY_TICKS;
                if (gone) {
                    rooms.deviceRoom.remove(entry.getKey(), room);
                }
                return gone;
            });
            if (room.members.isEmpty()
                    && (room.passiveSeeds.isEmpty() || now - room.lastLinkedTick > ClimateBalance.PASSIVE_KEEP_TICKS)) {
                // No devices: a passive hallway is kept a while after the last open door into it; anything else goes.
                remove(rooms, room);
                continue;
            }
            if (!level.isLoaded(anchorOf(room))) {
                // Its chunk is unloaded: freeze it. Reading outside there (LSO's shelter check reads blocks) loaded
                // the chunk synchronously every refresh: 9.7 % of the server thread (2026-12-13 spark BjL9U3JbxS).
                continue;
            }
            watchLinks(level, rooms, room, now);
            refreshReadings(level, room, now);
            room.step(ClimateBalance.STEP_TICKS);
        }
        if (coldSweat) {
            RoomClimateEffects.apply(level, rooms.rooms, rooms.deviceRoom.keySet());
        }
        if (now % SAVE_EVERY_TICKS == 0) {
            persist(rooms);
        }
    }

    /**
     * Runs the room scans that are due (asked for, or {@link ClimateBalance#RESCAN_TICKS} old), at most
     * {@link ClimateBalance#SCANS_PER_TICK} a tick, the longest-waiting first. A scan is bounded on its own
     * ({@link RoomScan}), so this caps how much flood filling a level does per tick however many rooms it has.
     */
    private static void runDueScans(ServerLevel level, LevelRooms rooms, long now) {
        for (int i = 0; i < ClimateBalance.SCANS_PER_TICK; i++) {
            ClimateRoom next = null;
            for (ClimateRoom room : rooms.rooms) {
                if (room.removed || (room.members.isEmpty() && room.passiveSeeds.isEmpty())) {
                    continue;
                }
                long waited = now - room.lastScanTick;
                boolean due = room.rescanRequested || waited >= room.scanIntervalTicks
                        || (room.blockChanged && waited >= ClimateBalance.PLUG_RESCAN_MIN_TICKS);
                if (due && (next == null || room.lastScanTick < next.lastScanTick)) {
                    next = room;
                }
            }
            if (next == null) {
                return;
            }
            rescan(level, rooms, next, now);
        }
    }

    /**
     * Reads the doors / trapdoors / gates on the room's edge (its {@link ClimateRoom.DoorLink}s): which stand open,
     * which have been open past their {@link ClimateBalance#DOOR_GRACE_TICKS} (air flows), and what each opens onto.
     * Doors never reshape a room; {@link ClimateRoom#step} eases each one's airflow. An active room's open door onto a
     * space nobody tracks starts a passive space there (a cave or a huge space counts as outside and is remembered).
     */
    private static void watchLinks(ServerLevel level, LevelRooms rooms, ClimateRoom room, long now) {
        boolean active = !room.isPassive();
        for (ClimateRoom.DoorLink link : room.links.values()) {
            if (!level.isLoaded(link.door)) {
                continue;
            }
            BlockState state = level.getBlockState(link.door);
            boolean open = ClimatePlugs.isOpenable(state) && !ClimatePlugs.seals(state);
            if (!open) {
                link.openedAt = -1;
            } else if (!link.open || link.openedAt < 0) {
                link.openedAt = now;
            }
            link.open = open;
            link.flowing = open && now - link.openedAt >= ClimateBalance.DOOR_GRACE_TICKS;
            resolveTarget(level, rooms, room, link, now, active);
            if (active && open && link.room != null && link.target == ClimateRoom.DoorLink.Target.ROOM) {
                link.room.lastLinkedTick = now;
            }
        }
    }

    /** What lies past {@code link}'s door right now: another space, the outside, or nothing air reaches. */
    private static void resolveTarget(ServerLevel level, LevelRooms rooms, ClimateRoom room, ClimateRoom.DoorLink link,
                                      long now, boolean active) {
        link.target = ClimateRoom.DoorLink.Target.NONE;
        link.room = null;
        BlockPos far = link.far;
        if (far == null || !level.isLoaded(far)) {
            return;
        }
        ClimateRoom other = rooms.cellIndex.get(far);
        if (other == room) {
            return;
        }
        if (other != null && !other.removed) {
            link.target = ClimateRoom.DoorLink.Target.ROOM;
            link.room = other;
            return;
        }
        Direction.Axis axis = Direction.getNearest(far.getX() - link.door.getX(), far.getY() - link.door.getY(),
                far.getZ() - link.door.getZ()).getAxis();
        if (RoomScan.blocks(level, far, level.getBlockState(far), axis)) {
            return;
        }
        if (RoomScan.seesSky(level, far) || now < link.hugeUntil) {
            link.target = ClimateRoom.DoorLink.Target.OUTSIDE;
            return;
        }
        if (!active || !link.open) {
            return; // only an active room's open door looks into a space nobody tracks (passive spaces never chain)
        }
        if (rooms.passiveScanTick == now) {
            return; // another door already flooded a passive space this step; this one waits a step (well inside its door grace)
        }
        rooms.passiveScanTick = now;
        ClimateRoom passive = createPassive(level, rooms, far, now);
        if (passive == null) {
            link.hugeUntil = now + ClimateBalance.KNOWN_HUGE_TTL_TICKS;
            link.target = ClimateRoom.DoorLink.Target.OUTSIDE;
            return;
        }
        ClimateRoom.DoorLink back = passive.links.get(link.door);
        if (back != null) {
            // The same door seen from the hallway: open since the same moment, so both sides start flowing together.
            back.open = true;
            back.openedAt = link.openedAt;
        }
        link.target = ClimateRoom.DoorLink.Target.ROOM;
        link.room = passive;
    }

    /**
     * A passive space past an open door: flood-filled from {@code seed} like any room but with no devices; it warms or
     * cools only through its doors. Null when the space is huge (a cave, the open world): that door leads outside.
     */
    @Nullable
    private static ClimateRoom createPassive(ServerLevel level, LevelRooms rooms, BlockPos seed, long now) {
        RoomScan.Result scan = scanRoom(level, List.of(seed), Set.of(), rooms.knownHuge);
        for (RoomScan.Hole hole : scan.holes()) {
            if (hole.kind() == RoomScan.Kind.HUGE) {
                return null;
            }
        }
        for (BlockPos cell : scan.cells()) {
            ClimateRoom touching = rooms.cellIndex.get(cell);
            if (touching != null && !touching.removed) {
                return touching; // the space is already tracked (reached another way)
            }
        }
        ClimateRoom room = new ClimateRoom();
        room.passiveSeeds = List.of(seed.immutable());
        room.lastLinkedTick = now;
        apply(level, rooms, room, scan, now);
        room.settleLeaks();
        restore(rooms, room);
        room.naturalC = naturalTemperatureC(level, readingCell(level, room));
        room.naturalReadTick = now;
        rooms.rooms.add(room);
        return room;
    }

    /** The cell past {@code door} on the side away from {@code cells}, or null (room on no side, or on both). */
    @Nullable
    static BlockPos farSide(Set<BlockPos> cells, BlockPos door) {
        for (Direction direction : Direction.values()) {
            BlockPos near = door.relative(direction), far = door.relative(direction.getOpposite());
            if (cells.contains(near) && !cells.contains(far)) {
                return far.immutable();
            }
        }
        return null;
    }

    /**
     * Where a room reads the outside temperature from the temperature mod: where the room itself is read, so the mod
     * judges it the way it judges a player standing there (Legendary Survival's shade under a roof, rain, altitude).
     * The first thermostat or thermometer's sensor cell (one block below it); else an air cell of the room; else its
     * first device. Reading at a device's own block put a venter set in a one-block roof under open sky, so the room
     * missed LSO's daytime shade (up to 5 C) that every player inside it got.
     */
    static BlockPos readingCell(ServerLevel level, ClimateRoom room) {
        for (ClimateDevice device : room.members.keySet()) {
            int y = device.climateSensorY();
            if (y != Integer.MIN_VALUE && !device.isRemoved()) {
                BlockPos at = device.climateAnchor();
                BlockPos sensor = new BlockPos(at.getX(), y, at.getZ());
                if (level.isLoaded(sensor)) {
                    return sensor;
                }
            }
        }
        List<BlockPos> cells = room.cellList;
        if (!cells.isEmpty()) {
            int size = cells.size();
            for (int tries = 0, index = size / 2; tries < 8; tries++, index = (index + 1) % size) {
                BlockPos cell = cells.get(index);
                if (level.isLoaded(cell) && level.getBlockState(cell).isAir()) {
                    return cell;
                }
            }
        }
        return anchorOf(room);
    }

    /** Where a room reads the outside: its first device, or a passive space's seed. */
    private static BlockPos anchorOf(ClimateRoom room) {
        if (!room.members.isEmpty()) {
            return room.members.keySet().iterator().next().climateAnchor();
        }
        // A room with neither devices nor seeds is about to be dropped; never index an empty list.
        return room.passiveSeeds.isEmpty() ? BlockPos.ZERO : room.passiveSeeds.get(0);
    }

    /** The once-a-step look at what can change without a block edit: outside, the room's heat sources, who is near. */
    private static void refreshReadings(ServerLevel level, ClimateRoom room, long now) {
        if (now - room.naturalReadTick >= ClimateBalance.NATURAL_REFRESH_TICKS) {
            room.naturalReadTick = now;
            room.naturalC = naturalTemperatureC(level, readingCell(level, room));
            if (TemperatureMods.usingColdSweat() && !room.indoorSources.isEmpty()) {
                // A Cold Sweat Hearth ramps its insulation without a block change, so look again now and then.
                room.indoorDirty = true;
            }
        }
        for (Map.Entry<BlockPos, net.minecraft.world.level.block.state.BlockState> source : room.indoorSources.entrySet()) {
            if (level.isLoaded(source.getKey())) {
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(source.getKey());
                if (state != source.getValue()) {
                    source.setValue(state);
                    room.indoorDirty = true;
                }
            }
        }
        if (room.indoorDirty && now - room.indoorSampledTick >= ClimateBalance.PLUG_RESCAN_MIN_TICKS) {
            room.indoorDirty = false;
            room.indoorSampledTick = now;
            // A handful of cells spread through the room: a reshaped room samples other cells, so the reading eases
            // toward the new sample (ClimateRoom#step) rather than jumping.
            room.indoorTargetC = sampleIndoorC(level, room);
            if (!room.indoorKnown) {
                room.indoorC = room.indoorTargetC;
                room.indoorKnown = true;
            }
        }
        net.minecraft.world.phys.AABB seen = room.bounds.inflate(PARTICLE_VIEW_BLOCKS);
        room.playersNear = false;
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            if (seen.contains(player.position())) {
                room.playersNear = true;
                break;
            }
        }
    }

    /** The mod's block heat, averaged over a few cells spread through the room (nothing else can see around its walls). */
    private static double sampleIndoorC(ServerLevel level, ClimateRoom room) {
        boolean lso = TemperatureMods.usingLegendarySurvival();
        if (room.indoorSources.isEmpty() || !(lso || TemperatureMods.usingColdSweat()) || room.cellList.isEmpty()) {
            return 0.0;
        }
        READING_NATURAL.set(true);
        try {
            double sum = 0.0;
            int read = 0;
            int size = room.cellList.size();
            for (int i = 0; i < INDOOR_SAMPLES; i++) {
                int index = i * size / INDOOR_SAMPLES;
                BlockPos cell = room.cellList.get(index);
                for (int tries = 0; tries < 8 && (!level.isLoaded(cell) || !level.getBlockState(cell).isAir()); tries++) {
                    index = (index + 1) % size;
                    cell = room.cellList.get(index);
                }
                if (!level.isLoaded(cell)) {
                    continue; // the mods read blocks around the cell: never an unloaded one
                }
                sum += lso ? LsoWorldTemp.blockInfluenceC(level, cell) : ColdSweatWorldTemp.blockInfluenceC(level, cell);
                read++;
            }
            return read == 0 ? room.indoorTargetC : sum / read;
        } catch (RuntimeException | LinkageError unreadable) {
            return 0.0;
        } finally {
            READING_NATURAL.set(false);
        }
    }

    /**
     * Re-floods the room. Every member's own blocks are always "in" a flood started from them, so flooding from all
     * members at once could never tell that a door closed between them. Instead: flood from the first member, absorb
     * any other room that flood now reaches (a door opened), keep the members whose blocks touch the flood, drop the
     * rest (they get their own room on their next report), and flood once more from the members kept.
     */
    private static void rescan(ServerLevel level, LevelRooms rooms, ClimateRoom room, long now) {
        ClimateDevice primary = room.members.isEmpty() ? null : room.members.keySet().iterator().next();
        List<BlockPos> primarySeeds = primary != null ? primary.climateSeeds() : room.passiveSeeds;
        if (primarySeeds.isEmpty() || !level.isLoaded(primarySeeds.get(0))) {
            // Its chunk is unloaded: reading it would load it synchronously (2026-12-13 spark). Try again later.
            room.lastScanTick = now;
            return;
        }
        if (primary == null) {
            BlockPos seed = primarySeeds.get(0);
            BlockState state = level.getBlockState(seed);
            if (RoomScan.blocks(level, seed, state, Direction.Axis.X) && RoomScan.blocks(level, seed, state, Direction.Axis.Y)
                    && RoomScan.blocks(level, seed, state, Direction.Axis.Z)) {
                remove(rooms, room); // a passive space whose first cell was filled in
                return;
            }
        }
        RoomScan.Result probe = scanRoom(level, primarySeeds,
                primary == null ? Set.of() : closedSeeds(List.of(primary)), rooms.knownHuge);
        // Absorb every other room this one now reaches (a door opened between them).
        for (BlockPos cell : probe.cells()) {
            ClimateRoom other = rooms.cellIndex.get(cell);
            if (other != null && other != room && !other.removed) {
                int mine = room.airBlocks(), theirs = other.airBlocks();
                room.offsetC = (room.offsetC * mine + other.offsetC * theirs) / (mine + theirs);
                for (Map.Entry<ClimateDevice, ClimateRoom.Member> entry : other.members.entrySet()) {
                    room.members.put(entry.getKey(), entry.getValue());
                    rooms.deviceRoom.put(entry.getKey(), room);
                }
                other.members.clear();
                remove(rooms, other);
            }
        }
        // A member that no longer touches the flood (a door closed between) leaves, taking the room's air with it.
        room.members.keySet().removeIf(member -> {
            boolean outside = member != primary && !touches(probe.cells(), member.climateSeeds());
            if (outside) {
                rooms.deviceRoom.remove(member, room);
                rooms.inheritedOffset.put(member, room.offsetC);
            }
            return outside;
        });
        RoomScan.Result scan = probe;
        if (room.members.size() > 1) {
            List<BlockPos> seeds = new ArrayList<>();
            for (ClimateDevice member : room.members.keySet()) {
                seeds.addAll(member.climateSeeds());
            }
            scan = scanRoom(level, seeds, closedSeeds(room.members.keySet()), rooms.knownHuge);
        }
        boolean unchanged = room.cells.equals(scan.cells()) && room.leakFaces() == scan.leakFaces()
                && room.links.keySet().equals(new HashSet<>(scan.plugs()));
        apply(level, rooms, room, scan, now);
        room.scanIntervalTicks = unchanged
                ? Math.min(room.scanIntervalTicks * 2, ClimateBalance.RESCAN_MAX_TICKS)
                : ClimateBalance.RESCAN_TICKS;
    }

    /** Whether any of {@code seeds} is in {@code cells} or right beside one of them. */
    private static boolean touches(Set<BlockPos> cells, List<BlockPos> seeds) {
        for (BlockPos seed : seeds) {
            if (cells.contains(seed)) {
                return true;
            }
            for (Direction direction : Direction.values()) {
                if (cells.contains(seed.relative(direction))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void remove(LevelRooms rooms, ClimateRoom room) {
        room.removed = true;
        rooms.rooms.remove(room);
        for (BlockPos cell : room.cells) {
            if (rooms.cellIndex.get(cell) == room) {
                rooms.cellIndex.remove(cell);
            }
        }
    }

    /** Forgets {@code level}'s rooms; driven by {@link RoomClimateEvents}. */
    static void forget(Level level) {
        LEVELS.remove(level);
    }
}
