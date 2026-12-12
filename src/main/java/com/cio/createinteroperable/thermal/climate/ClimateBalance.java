package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.CIOConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The room heat budget's numbers. The tunable ones live in the config ({@code climate} section) so balance can be
 * changed without a rebuild; the rest are fixed here.
 *
 * <h3>The model</h3>
 * One heat unit (HU) is the heat 1 mB of steam gives up; 1 mB of cold air delivered takes 1 HU out. Every heater and
 * cooler in one flood-filled room reports its HU/t; the room's load is what one degree C away from the outside
 * temperature costs per tick: its air blocks plus its holes ({@link RoomScan.Hole}), each hole by its area, the way it
 * faces (heat escapes up, cold escapes down) and whether it is major. The room drifts toward
 * {@code natural + netHU / load} with a time constant that grows with its size. Heater tiers (WARM / HOT / BLAZING)
 * say how hard the heater works, never what the room reads.
 */
public final class ClimateBalance {
    /** Chebyshev reach from the nearest device; past it the room's edge is a leak. */
    public static final int ROOM_MAX_RANGE = 24;
    /** How often a room's shape and outside temperature are re-read, ticks. */
    public static final int RESCAN_TICKS = 100;
    /**
     * How far the wait between rescans of an unchanged room can stretch, ticks (30 s). Only a safety net: any block
     * change at the room (a player's, a piston's, an explosion's, a contraption's: {@link RoomClimateEvents}) asks for
     * one within {@link #PLUG_RESCAN_MIN_TICKS}, and doors are watched every step. The panel and goggles count it down.
     */
    public static final int RESCAN_MAX_TICKS = 600;
    /** How often a room re-reads the temperature outside. */
    public static final int NATURAL_REFRESH_TICKS = 100;
    /** A door or trapdoor on a room's edge that changes re-scans the room, but no sooner than this after the last scan. */
    public static final int PLUG_RESCAN_MIN_TICKS = 40;
    /** How often room temperatures step and effects reapply, ticks. */
    public static final int STEP_TICKS = 20;
    /** A device that has not reported for this long leaves its room. */
    public static final int MEMBER_EXPIRY_TICKS = 40;
    /** Smallest room time constant, ticks. */
    public static final double MIN_TAU_TICKS = 20;
    /** A changed leak eases in over this time constant, ticks (air takes a while to drain out). */
    public static final double LEAK_TAU_TICKS = 600;
    /** A leak that grows (a door just opened) waits this long before it starts to bite, ticks: air takes a moment to move. */
    public static final int LEAK_GRACE_TICKS = 60;
    /** A growing leak eases in over this longer time constant, ticks, so opening doors never drops the room in one go. */
    public static final double LEAK_OPEN_TAU_TICKS = 1000;
    /**
     * Every door, trapdoor and gate is the edge of a space, open or shut: the two sides are separate spaces joined by a
     * {@linkplain ClimateRoom.DoorLink door link}. One that opens passes no air for this long, ticks (10 s), so walking
     * through costs nothing; left open, its airflow eases in over {@link #DOOR_OPEN_TAU_TICKS}. Shut, it stops at once.
     */
    public static final int DOOR_GRACE_TICKS = 200;
    /** An open door's airflow eases in over this time constant, ticks (60 s). */
    public static final double DOOR_OPEN_TAU_TICKS = 1200;
    /** A space with no devices of its own is kept this long after the last open door into it shut, ticks (5 min). */
    public static final long PASSIVE_KEEP_TICKS = 6000;
    /** The room's mod block heat ({@link ClimateRoom#indoorC}) eases toward a new sample over this, ticks. */
    public static final double INDOOR_TAU_TICKS = 200;
    /** A room counts as still recalculating while a hole load is this fraction (of the room's load) off its scanned value. */
    public static final double SETTLED_FRACTION = 0.03;
    /** A hole of this many faces or more (3x3) is major. */
    public static final int MAJOR_HOLE_AREA = 9;
    /**
     * A room with at least this many leak faces, and more of them than air blocks, is open space, not a room (a venter
     * or radiator standing outdoors: a cell or two ringed by sky). Below it a tiny room with a small hole still counts.
     */
    public static final int OPEN_MIN_FACES = 4;
    /**
     * A room whose every starting cell sees the sky (a venter blowing up out of a trench, a radiator on open ground) is
     * open space while it has no more than this many air blocks per leak face; a big room with one skylight over its
     * radiator stays a room.
     */
    public static final int OPEN_SKY_AIR_PER_FACE = 4;
    /** An opening into a huge space (a cave, the open world past the reach) counts as at most this many faces. */
    public static final int HUGE_SPACE_FACES_CAP = 25;
    /** How long a hole known to open into a huge space is remembered without scanning behind it again, ticks (10 min). */
    public static final long KNOWN_HUGE_TTL_TICKS = 12_000;
    /** At most this many room scans run per level per tick; the rest wait their turn. */
    public static final int SCANS_PER_TICK = 1;
    /** Heated air collects high and cold air low: the offset is this much stronger at the top (bottom) of the room than its mean. */
    public static final double STRATIFICATION = 0.15;

    /** Warmth (or chill) felt right at a working heater's (cooler's) surface at full output, C, fading to 0 by {@link #SURFACE_RADIUS}. */
    public static final double SURFACE_MAX_C = 2.0;
    public static final double SURFACE_RADIUS = 3.0;

    private ClimateBalance() {
    }

    /**
     * HU/t per degree C one open door block passes, wide open: a doorway moves air like a major hole, so a leak face
     * times {@link #majorHoleMultiplier()} (0.4 by default; a 2-tall door to the outside costs 0.8, like 80 air blocks).
     */
    public static double doorLoss() {
        return leakLoss() * majorHoleMultiplier();
    }

    /** HU/t per air block per degree C. */
    public static double blockLoss() {
        return read(CIOConfig.CLIMATE_BLOCK_LOSS, 0.01);
    }

    /** HU/t per leak face per degree C. */
    public static double leakLoss() {
        return read(CIOConfig.CLIMATE_LEAK_LOSS, 0.1);
    }

    /** Room time constant, ticks per air block. */
    public static double inertiaTicksPerBlock() {
        return read(CIOConfig.CLIMATE_INERTIA_TICKS_PER_BLOCK, 2.0);
    }

    /** Blocks a flood fill explores before the space counts as huge. */
    public static int roomMaxBlocks() {
        try {
            return CIOConfig.CLIMATE_ROOM_MAX_BLOCKS.get();
        } catch (IllegalStateException | NullPointerException notLoaded) {
            return 2000;
        }
    }

    /** How much faster a hole leaks in the direction the air wants to go (up for heat, down for cold). */
    public static double directionalLeak() {
        return read(CIOConfig.CLIMATE_DIRECTIONAL_LEAK, 3.0);
    }

    /** Per-face leak multiplier for a major hole. */
    public static double majorHoleMultiplier() {
        return read(CIOConfig.CLIMATE_MAJOR_HOLE_MULTIPLIER, 4.0);
    }

    /** mB/t of steam per Steam Engine's worth of boiler power. */
    public static int steamPerEngine() {
        try {
            return CIOConfig.CLIMATE_STEAM_PER_ENGINE.get();
        } catch (IllegalStateException | NullPointerException notLoaded) {
            return 120;
        }
    }

    /**
     * HU/t per degree C one hole costs: its area at the leak rate, times {@link #directionalLeak()} when it faces the
     * way the air escapes (up while heating, down while cooling) or divided by it the other way, times
     * {@link #majorHoleMultiplier()} when major.
     */
    public static double holeLoad(RoomScan.Hole hole, boolean heating) {
        double direction = switch (hole.facing()) {
            case UP -> heating ? directionalLeak() : 1.0 / directionalLeak();
            case DOWN -> heating ? 1.0 / directionalLeak() : directionalLeak();
            case SIDE -> 1.0;
        };
        return hole.area() * leakLoss() * direction * (hole.major() ? majorHoleMultiplier() : 1.0);
    }

    private static double read(ModConfigSpec.DoubleValue value, double fallback) {
        try {
            return value.get();
        } catch (IllegalStateException | NullPointerException notLoaded) {
            return fallback;
        }
    }
}
