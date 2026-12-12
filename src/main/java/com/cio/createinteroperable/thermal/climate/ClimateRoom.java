package com.cio.createinteroperable.thermal.climate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One flood-filled room and its heat budget, shared by every heater and cooler inside it. Server side only; owned
 * by {@link RoomClimates}.
 *
 * <p>Its temperature is {@code naturalC + indoorC + offsetC}: {@code naturalC} is the temperature outside (the
 * temperature mod's reading there without CIO's own rooms, or the biome's), {@code indoorC} what heat sources CIO doesn't
 * run add on average (Legendary Survival Overhaul's Heater and Cooler, campfires; that mod already warms a player by
 * distance, so this only informs the room's readings and what its devices must do), and {@code offsetC} drifts
 * every {@link ClimateBalance#STEP_TICKS} toward {@link #targetOffsetC()} with a time constant of
 * {@link ClimateBalance#inertiaTicksPerBlock()} per air block.</p>
 *
 * <p>Its load is its air blocks plus its {@linkplain RoomScan.Hole holes}. A hole costs more while it faces the way the
 * air escapes (up while the room is heated, down while it is cooled), so the hole part is kept twice, for heating and
 * for cooling, and each eases toward a newly scanned value over {@link ClimateBalance#LEAK_TAU_TICKS}: a wall knocked
 * through drains the room over half a minute, not in one step.</p>
 *
 * <p>A room is one <b>space</b>: every door, trapdoor and gate is its edge, open or shut, so opening one never
 * reshapes anything. Each is a {@link DoorLink} to the space past it (another room, a {@linkplain #isPassive passive}
 * hallway, or the outside): open past its grace, heat flows through it by the temperature difference
 * ({@link #linkHeatHU}, {@link #linkConductance}).</p>
 *
 * <p>Heat collects high and cold settles low: {@link #offsetAtC} spreads the offset over the room's height
 * ({@link ClimateBalance#STRATIFICATION}).</p>
 */
public final class ClimateRoom {
    static final class Member {
        double hu;
        long lastReport;
    }

    /**
     * One door, trapdoor or gate on the room's edge and what lies past it. Shut, it passes nothing. Open, it passes
     * nothing for {@link ClimateBalance#DOOR_GRACE_TICKS} (walking through is free), then its conductance eases up to
     * {@link ClimateBalance#doorLoss()} per door block over {@link ClimateBalance#DOOR_OPEN_TAU_TICKS}: heat flows by the
     * temperature difference to the space past it, or to the outside air. The spaces never merge.
     */
    public static final class DoorLink {
        /** What is past the door. */
        public enum Target {
            /** Nothing air can reach (a wall, an unknown space nobody tracks). */
            NONE,
            /** Another space (active or passive). */
            ROOM,
            /** The sky, a cave, the world past the reach: outside air at the outside temperature. */
            OUTSIDE
        }

        final BlockPos door;
        /** The cell just past the door on the far side, or null when no side of it faces away from the room. */
        @org.jetbrains.annotations.Nullable
        BlockPos far;
        Target target = Target.NONE;
        @org.jetbrains.annotations.Nullable
        ClimateRoom room;
        boolean open;
        /** When it opened (game time), -1 while shut. */
        long openedAt = -1;
        /** Open past its grace: air flows. */
        boolean flowing;
        /** Conductance now, HU/t per C (eased). */
        double g;
        /** Until this game time a far side found to be huge is taken as outside without scanning it again. */
        long hugeUntil;

        DoorLink(BlockPos door) {
            this.door = door.immutable();
        }

        /** The conductance it is easing toward. */
        double want() {
            return flowing && target != Target.NONE ? ClimateBalance.doorLoss() : 0.0;
        }

        /** The temperature on the far side, C (the home room's baseline when nothing is known: no flow then). */
        double farTemperatureC(ClimateRoom home) {
            if (target == Target.OUTSIDE) {
                return home.naturalC;
            }
            if (target == Target.ROOM && room != null && !room.removed && Double.isFinite(room.temperatureC())) {
                return room.temperatureC();
            }
            return home.baselineC();
        }

        public BlockPos door() {
            return door;
        }

        public Target target() {
            return target;
        }

        /** The space past the door when {@link #target()} is ROOM, else null. */
        @org.jetbrains.annotations.Nullable
        public ClimateRoom farRoom() {
            return target == Target.ROOM ? room : null;
        }

        public boolean isOpen() {
            return open;
        }

        public boolean isFlowing() {
            return flowing;
        }

        /** HU/t per C passing right now. */
        public double conductance() {
            return g;
        }
    }

    final Map<ClimateDevice, Member> members = new IdentityHashMap<>();
    Set<BlockPos> cells = Set.of();
    /** {@link #cells} as a list, for picking random cells. */
    List<BlockPos> cellList = List.of();
    int deviceBlocks;
    List<RoomScan.Hole> holes = List.of();
    /** Where the holes are, cell by cell (the latest scan's, capped): what the MAP tab and the leak overlay show. */
    List<RoomScan.Leak> leaks = List.of();
    /** The hole load (HU/t per C) the room currently uses, while heated and while cooled; eases toward the scanned one. */
    double leakHeating;
    double leakCooling;
    boolean leaksInitialised;
    /** Ticks left before a growing leak starts to count (see {@link ClimateBalance#LEAK_GRACE_TICKS}). */
    int leakGrace = ClimateBalance.LEAK_GRACE_TICKS;
    /**
     * The air blocks the room's losses and inertia count right now: a room that grows (a door left open onto a hall)
     * eases toward its new size like a leak, a room that shrinks takes its new size at once. NaN until first stepped.
     */
    double airEff = Double.NaN;
    /** The height span heat stratifies over; eases like {@link #airEff} when the room grows. NaN until first stepped. */
    double strataLowY = Double.NaN, strataHighY = Double.NaN;
    /** Every door / trapdoor / gate on the room's edge (they are its plugs), by position, and the space past each. */
    Map<BlockPos, DoorLink> links = Map.of();
    /** A space with no devices (a hallway past an open door): the cell its flood starts from. Empty for an active room. */
    List<BlockPos> passiveSeeds = List.of();
    /** Last game time an open door joined an active room to this one (a passive space is kept a while after). */
    long lastLinkedTick;
    AABB bounds = new AABB(BlockPos.ZERO);
    double naturalC = Double.NaN;
    long naturalReadTick;
    /** Blocks in or around the room with temperature-mod block heat, and each one's state when last looked at. */
    Map<BlockPos, net.minecraft.world.level.block.state.BlockState> indoorSources = Map.of();
    /** Mean degrees C those sources add across the room; only the mod's flood fill can tell, so it is read on change. */
    double indoorC;
    /** The latest sample {@link #indoorC} eases toward ({@link ClimateBalance#INDOOR_TAU_TICKS}), so a reshaped room never jumps. */
    double indoorTargetC;
    /** Whether {@link #indoorC} has been sampled once (the first sample is taken as it is). */
    boolean indoorKnown;
    boolean indoorDirty;
    long indoorSampledTick;
    /** Ice and snow in or bordering the room at the last scan, so melting needn't re-read the whole room. */
    List<BlockPos> iceAndSnow = List.of();
    /** Water sources in the room at the last scan, so freezing needn't re-read the whole room. */
    List<BlockPos> waterSources = List.of();
    /** Whether a player is close enough to see this room's particles; refreshed each step. */
    boolean playersNear;
    /** The EFFECTS setting of the thermostat whose zone holds this room, stamped on its beat ({@link #particles}). */
    private RoomParticles particles = RoomParticles.FULL;
    private long particlesStampedAt = Long.MIN_VALUE / 2;
    /** A stamp older than this (no thermostat beat: broken, unloaded, room left the zone) falls back to FULL. */
    private static final long PARTICLES_STAMP_TICKS = 100;
    /** How long this room waits between rescans: doubles while scans find nothing new. */
    int scanIntervalTicks = ClimateBalance.RESCAN_TICKS;
    /** A block at the room changed: rescan, but not sooner than {@link ClimateBalance#PLUG_RESCAN_MIN_TICKS} after the last. */
    boolean blockChanged;
    /** Identifies this room to clients ({@link RoomClimateSync}). */
    final int syncId = NEXT_SYNC_ID.getAndIncrement();
    /** Goes up each time a scan changes {@link #cells}, so clients are only sent cells they lack. */
    int cellsVersion;
    double offsetC;
    /**
     * Open space, not a room: the devices stand outdoors (or in a cave) with nothing closed around them, so the "room"
     * the flood found is a cell or two ringed by sky. It never moves off the outside temperature. Set on every scan by
     * {@link RoomClimates} ({@link ClimateBalance#OPEN_MIN_FACES}).
     */
    boolean open;
    long lastScanTick;
    boolean rescanRequested;
    boolean removed;

    private static final java.util.concurrent.atomic.AtomicInteger NEXT_SYNC_ID = new java.util.concurrent.atomic.AtomicInteger();
    /** How close the eased leak (HU/t per C), air (blocks) and span (blocks) must come before they take the scanned value. */
    private static final double LEAK_SNAP = 1e-3, AIR_SNAP_BLOCKS = 0.5, SPAN_SNAP = 0.01;

    ClimateRoom() {
    }

    /** The room's water sources as of the last scan; any may have changed since, so read the block before acting. */
    public List<BlockPos> waterSources() {
        return waterSources;
    }

    /** Something changed a block in or around this room, so its shape needs another look. */
    public void noteBlockChange() {
        blockChanged = true;
    }

    /** Every device reporting into this room right now (heaters, coolers, thermostats). A read-only view. */
    public java.util.Collection<ClimateDevice> devices() {
        return java.util.Collections.unmodifiableSet(members.keySet());
    }

    /** Every cell of the room, the devices' own blocks included. Replaced wholesale on rescan, never mutated. */
    public Set<BlockPos> cells() {
        return cells;
    }

    public boolean contains(BlockPos pos) {
        return cells.contains(pos);
    }

    /** Whether something standing with its feet at {@code pos} is inside (feet or head cell in the room). */
    public boolean holdsEntityAt(BlockPos feet) {
        return cells.contains(feet) || cells.contains(feet.above());
    }

    /** Air blocks: the room without the devices' own blocks. */
    public int airBlocks() {
        return Math.max(1, cells.size() - deviceBlocks);
    }

    public List<RoomScan.Hole> holes() {
        return holes;
    }

    /** Where the room's holes are, cell by cell, as of the latest scan. */
    public List<RoomScan.Leak> leaks() {
        return leaks;
    }

    /** Total leak faces over every hole. */
    public int leakFaces() {
        int sum = 0;
        for (RoomScan.Hole hole : holes) {
            sum += hole.area();
        }
        return sum;
    }

    /** Whether any hole is major (3x3 or bigger, or into a huge space like a cave). */
    public boolean majorLeak() {
        for (RoomScan.Hole hole : holes) {
            if (hole.major()) {
                return true;
            }
        }
        return false;
    }

    /** The scanned hole load (HU/t per C) while heated, or cooled. */
    double scannedLeak(boolean heating) {
        double sum = 0;
        for (RoomScan.Hole hole : holes) {
            sum += ClimateBalance.holeLoad(hole, heating);
        }
        return sum;
    }

    /** Whether the room is being heated (net HU at least 0) rather than cooled. */
    public boolean heating() {
        return netHU() >= 0;
    }

    /** HU/t that one degree C away from outside costs this room right now. */
    public double loadPerC() {
        return loadPerC(heating());
    }

    /** HU/t one degree C costs while the room is heated ({@code true}) or cooled; open doors included. */
    public double loadPerC(boolean heating) {
        return Math.max(1e-3, airLoadBlocks() * ClimateBalance.blockLoss() + (heating ? leakHeating : leakCooling)
                + linkConductance());
    }

    /** Whether this is a space with no devices of its own, tracked only because an open door joins it to one. */
    public boolean isPassive() {
        return members.isEmpty();
    }

    /** Whether this is open space rather than a room: nothing here can heat or cool it (see {@link #open}). */
    public boolean isOpen() {
        return open;
    }

    /** The doors on the room's edge. A read-only view. */
    public java.util.Collection<DoorLink> links() {
        return java.util.Collections.unmodifiableCollection(links.values());
    }

    /** HU/t per C all open doors pass right now. */
    public double linkConductance() {
        double sum = 0;
        for (DoorLink link : links.values()) {
            sum += link.g;
        }
        return sum;
    }

    /**
     * HU/t the open doors would bring in if the room sat at its baseline (negative = they take heat out): each door's
     * conductance times the far side's temperature over the baseline. With {@link #loadPerC} counting the doors, the
     * room settles at {@code (netHU + this) / load}.
     */
    public double linkHeatHU() {
        double base = baselineC();
        if (!Double.isFinite(base)) {
            return 0.0;
        }
        double sum = 0;
        for (DoorLink link : links.values()) {
            if (link.g > 0) {
                sum += link.g * (link.farTemperatureC(this) - base);
            }
        }
        return sum;
    }

    /** The air blocks the losses count right now (see {@link #airEff}). */
    public double airLoadBlocks() {
        return Double.isNaN(airEff) ? airBlocks() : airEff;
    }

    /** Sum of every heater's HU/t (positive). */
    public double heatingHU() {
        double sum = 0;
        for (Member member : members.values()) {
            if (member.hu > 0) {
                sum += member.hu;
            }
        }
        return sum;
    }

    /** Sum of every cooler's HU/t, as a positive number. */
    public double coolingHU() {
        double sum = 0;
        for (Member member : members.values()) {
            if (member.hu < 0) {
                sum -= member.hu;
            }
        }
        return sum;
    }

    /** The HU/t {@code device} last reported into this room (0 when it is not a member). */
    public double reportedHU(ClimateDevice device) {
        Member member = members.get(device);
        return member == null ? 0.0 : member.hu;
    }

    public double netHU() {
        return heatingHU() - coolingHU();
    }

    /** Where the room is heading: degrees C above (below, if negative) the outside temperature. */
    public double targetOffsetC() {
        if (open) {
            return 0.0; // open air stays at the outside temperature, however hard its devices run
        }
        return (netHU() + linkHeatHU()) / loadPerC();
    }

    /**
     * The offset a player in the room feels, and a thermometer in it shows, C: what the room's thermostats and
     * thermometers read (the mean of their readings, each at its own height), so the room has one temperature
     * wherever you stand in it. With no sensor, the room's mean ({@link #offsetC()}).
     */
    public double feltOffsetC() {
        double sum = 0;
        int n = 0;
        for (ClimateDevice device : members.keySet()) {
            int y = device.climateSensorY();
            if (y != Integer.MIN_VALUE && !device.isRemoved()) {
                sum += offsetAtC(y);
                n++;
            }
        }
        return n > 0 ? sum / n : offsetC;
    }

    /** Degrees C the room on average sits above (below) its natural temperature. */
    public double offsetC() {
        return offsetC;
    }

    /**
     * The offset at height {@code y}: heat collects high and cold settles low, so a heated room's offset is up to
     * {@link ClimateBalance#STRATIFICATION} stronger at its top and weaker at its bottom, a cooled room's the other way
     * round. The room's mean stays {@link #offsetC()}.
     */
    public double offsetAtC(int y) {
        double low = Double.isNaN(strataLowY) ? bounds.minY : strataLowY;
        double high = Double.isNaN(strataHighY) ? bounds.maxY - 1 : strataHighY;
        return stratifiedOffsetC(offsetC, low, high, y);
    }

    /** {@link #offsetAtC} for a room reaching from {@code low} to {@code high} with mean offset {@code offset}. */
    static double stratifiedOffsetC(double offset, double low, double high, int y) {
        if (high <= low) {
            return offset;
        }
        double relative = ((y - low) / (high - low)) * 2.0 - 1.0; // -1 bottom .. +1 top
        double toward = offset >= 0 ? relative : -relative;
        return offset * (1.0 + ClimateBalance.STRATIFICATION * Math.max(-1.0, Math.min(1.0, toward)));
    }

    /** The temperature outside, C; NaN until first read. */
    public double naturalC() {
        return naturalC;
    }

    /** What the room would read with none of its own devices running, heat sources CIO doesn't run included, C. */
    public double baselineC() {
        return naturalC + indoorC;
    }

    /** Server: the zone's thermostat sets this room's EFFECTS setting; it holds while the thermostat keeps stamping it. */
    public void stampParticles(RoomParticles mode, long now) {
        particles = mode;
        particlesStampedAt = now;
    }

    /** How much of this room's particles to draw: its thermostat's EFFECTS setting, FULL with none. */
    public RoomParticles particles(long now) {
        return now - particlesStampedAt <= PARTICLES_STAMP_TICKS ? particles : RoomParticles.FULL;
    }

    /** The room's mean temperature, C; NaN until the natural temperature is first read. */
    public double temperatureC() {
        return baselineC() + offsetC;
    }

    /** The room's temperature at height {@code y} (see {@link #offsetAtC}), C; NaN until first read. */
    public double temperatureAtC(int y) {
        return baselineC() + offsetAtC(y);
    }

    /** Where the room's temperature is heading, C. */
    public double targetTemperatureC() {
        return baselineC() + targetOffsetC();
    }

    /** HU/t it takes to hold the room at {@code targetC} with no other heat source (negative = cooling needed). */
    public double huToHold(double targetC) {
        return (targetC - baselineC()) * loadPerC(targetC >= baselineC()) - linkHeatHU();
    }

    public AABB bounds() {
        return bounds;
    }

    public boolean isRemoved() {
        return removed;
    }

    /**
     * The room controller's learned correction, HU/t (signed, + heat): heat the room needs beyond what the model
     * predicts (air that never arrives, losses the model misses). Grows while the room reads off the setting, so those
     * losses are paid in extra output instead of a room that settles a degree or two short ({@code RoomDemand}).
     */
    private double trimHU;
    /** When {@link #trimHU} was last worked on (game time), or {@code Long.MIN_VALUE} before the first time. */
    private long trimTick = Long.MIN_VALUE;

    public double trimHU() {
        return trimHU;
    }

    public long trimTick() {
        return trimTick;
    }

    public void setTrim(double hu, long tick) {
        trimHU = Double.isFinite(hu) ? hu : 0.0;
        trimTick = tick;
    }

    /** Where the sensors' reading was heading at the controller's last step, C (NaN before it): is the room steady? */
    private double lastHeadingC = Double.NaN;

    public double lastHeadingC() {
        return lastHeadingC;
    }

    public void setLastHeadingC(double headingC) {
        lastHeadingC = headingC;
    }

    /**
     * How much stronger (or weaker) the offset reads at height {@code y} than the room's mean, for a room held warm
     * ({@code warm}) or cool: the stratification of {@link #offsetAtC}, as a factor (0.85 .. 1.15). A sensor at
     * {@code y} reads {@code baseline + factor x offset}.
     */
    public double sensorFactor(int y, boolean warm) {
        double low = Double.isNaN(strataLowY) ? bounds.minY : strataLowY;
        double high = Double.isNaN(strataHighY) ? bounds.maxY - 1 : strataHighY;
        return stratifiedOffsetC(warm ? 1.0 : -1.0, low, high, y) / (warm ? 1.0 : -1.0);
    }

    /** How long the room takes to follow a change in its heat, ticks (its temperature's time constant). */
    public double responseTicks() {
        return timeConstantTicks();
    }

    double timeConstantTicks() {
        return Math.max(ClimateBalance.MIN_TAU_TICKS, ClimateBalance.inertiaTicksPerBlock() * airLoadBlocks());
    }

    /**
     * Moves the hole loads, the counted air and the stratified span toward the scanned ones, the mod's block heat toward
     * its sample, and the offset toward its target, by {@code dtTicks}. Anything that grows (more leak, more air) waits
     * {@link ClimateBalance#LEAK_GRACE_TICKS} and then eases in slowly, slower still when a door left open caused it;
     * a shrinking leak eases out, shrinking air and span take effect at once.
     */
    void step(int dtTicks) {
        double wantHeating = scannedLeak(true), wantCooling = scannedLeak(false);
        int air = airBlocks();
        double low = bounds.minY, high = bounds.maxY - 1;
        if (Double.isNaN(airEff) || air < airEff) {
            airEff = air;
        }
        if (Double.isNaN(strataLowY) || low >= strataLowY) {
            strataLowY = low;
        }
        if (Double.isNaN(strataHighY) || high <= strataHighY) {
            strataHighY = high;
        }
        boolean leakGrowing = wantHeating > leakHeating + 1e-6 || wantCooling > leakCooling + 1e-6;
        boolean airGrowing = air > airEff + 1e-6 || low < strataLowY - 1e-6 || high > strataHighY + 1e-6;
        boolean growing = leakGrowing || airGrowing;
        if (growing && leakGrace > 0) {
            leakGrace = Math.max(0, leakGrace - dtTicks);
        } else if (!growing) {
            leakGrace = ClimateBalance.LEAK_GRACE_TICKS;
        }
        // Doors: an open one (past its grace) eases its airflow in; a shut one stops it at once.
        double doorAlpha = Math.min(1.0, dtTicks / ClimateBalance.DOOR_OPEN_TAU_TICKS);
        for (DoorLink link : links.values()) {
            double want = link.want();
            if (want > link.g) {
                link.g += (want - link.g) * doorAlpha;
                if (want - link.g < LEAK_SNAP) {
                    link.g = want;
                }
            } else {
                link.g = want;
            }
        }
        if (!(growing && leakGrace > 0)) {
            double openAlpha = Math.min(1.0, dtTicks / ClimateBalance.LEAK_OPEN_TAU_TICKS);
            double closeAlpha = Math.min(1.0, dtTicks / ClimateBalance.LEAK_TAU_TICKS);
            leakHeating += (wantHeating - leakHeating) * (wantHeating > leakHeating ? openAlpha : closeAlpha);
            leakCooling += (wantCooling - leakCooling) * (wantCooling > leakCooling ? openAlpha : closeAlpha);
            airEff += (air - airEff) * openAlpha;
            strataLowY += (low - strataLowY) * openAlpha;
            strataHighY += (high - strataHighY) * openAlpha;
            // Easing only ever approaches its target: land on it once close, or the room counts as "growing" for
            // half an hour (the grace never re-arms, the readout keeps settling).
            if (Math.abs(wantHeating - leakHeating) < LEAK_SNAP) {
                leakHeating = wantHeating;
            }
            if (Math.abs(wantCooling - leakCooling) < LEAK_SNAP) {
                leakCooling = wantCooling;
            }
            if (Math.abs(air - airEff) < AIR_SNAP_BLOCKS) {
                airEff = air;
            }
            if (Math.abs(low - strataLowY) < SPAN_SNAP) {
                strataLowY = low;
            }
            if (Math.abs(high - strataHighY) < SPAN_SNAP) {
                strataHighY = high;
            }
        }
        indoorC += (indoorTargetC - indoorC) * Math.min(1.0, dtTicks / ClimateBalance.INDOOR_TAU_TICKS);
        double target = targetOffsetC();
        double alpha = Math.min(1.0, dtTicks / timeConstantTicks());
        offsetC += (target - offsetC) * alpha;
    }

    /** The room's doors / trapdoors / gates (positions). */
    public java.util.Set<BlockPos> plugPositions() {
        return links.keySet();
    }

    /** True while the room's losses are still catching up with a change (a door, a hole), so readings will drift. */
    public boolean settling() {
        return mixProgress() < 1.0 - ClimateBalance.SETTLED_FRACTION;
    }

    /**
     * How far the room's counted load has caught up with its scanned one after a change (a door left open, a hole
     * closed), 0..1: the smaller over the larger, for heating and for cooling, whichever lags more. 1 = settled.
     */
    public double mixProgress() {
        double air = airBlocks() * ClimateBalance.blockLoss(), eased = airLoadBlocks() * ClimateBalance.blockLoss();
        double doors = linkConductance(), doorsWanted = 0;
        for (DoorLink link : links.values()) {
            doorsWanted += link.want();
        }
        return Math.min(ratio(eased + leakHeating + doors, air + scannedLeak(true) + doorsWanted),
                ratio(eased + leakCooling + doors, air + scannedLeak(false) + doorsWanted));
    }

    private static double ratio(double a, double b) {
        double hi = Math.max(a, b);
        return hi < 1e-6 ? 1.0 : Math.min(a, b) / hi;
    }

    /** Ticks until the first open door still in its grace starts passing air; 0 when none is pending. */
    public int doorGraceTicksLeft(long now) {
        long left = 0;
        for (DoorLink link : links.values()) {
            if (link.open && !link.flowing && link.openedAt >= 0 && link.target != DoorLink.Target.NONE) {
                long l = ClimateBalance.DOOR_GRACE_TICKS - (now - link.openedAt);
                left = left == 0 ? Math.max(0, l) : Math.min(left, Math.max(0, l));
            }
        }
        return (int) left;
    }

    /**
     * Ticks until the room is scanned again (0 when one is due or asked for): its rescan interval, or sooner after a
     * block edit at the room ({@link ClimateBalance#PLUG_RESCAN_MIN_TICKS}). What the panel's countdown shows.
     */
    public int ticksToRescan(long now) {
        if (rescanRequested) {
            return 0;
        }
        long waited = now - lastScanTick;
        long left = scanIntervalTicks - waited;
        if (blockChanged) {
            left = Math.min(left, ClimateBalance.PLUG_RESCAN_MIN_TICKS - waited);
        }
        return (int) Math.max(0, left);
    }

    /** Game time of the room's latest scan: a thermostat re-reads where the air gets out whenever this moves. */
    public long scanStamp() {
        return lastScanTick;
    }

    /** Takes the scanned hole loads at once (a brand-new room has no history to ease from). */
    void settleLeaks() {
        leakHeating = scannedLeak(true);
        leakCooling = scannedLeak(false);
        airEff = airBlocks();
        strataLowY = bounds.minY;
        strataHighY = bounds.maxY - 1;
        leaksInitialised = true;
    }
}
