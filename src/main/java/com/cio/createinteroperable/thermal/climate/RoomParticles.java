package com.cio.createinteroperable.thermal.climate;

import net.minecraft.util.RandomSource;

/**
 * How much of a room's particles are drawn, chosen on a thermostat's EFFECTS tab for its whole zone. Covers the warm /
 * cold air drifting through the room (CIO's own particles, or Cold Sweat's warm_air / cold_air: both are sent by
 * {@link RoomAirParticles}, so Cold Sweat itself is never touched) and what the zone's venters blow out of their grilles
 * (CIO's puffs, steam, and Create's air-flow particle on the client).
 */
public enum RoomParticles {
    /** Everything, as before. */
    FULL(1f, 1f),
    /** A quarter: fewer puffs per burst and fewer bursts, so it reads as a quarter of the effect. */
    REDUCED(0.25f, 0.25f),
    /** Only the venters' grille particles; no air drifting through the room. */
    VENTERS(0f, 1f),
    /** Nothing in the room. */
    NONE(0f, 0f);

    private static final RoomParticles[] VALUES = values();

    /** Share of the room's drifting air kept. */
    public final float roomAir;
    /** Share of the venters' grille particles kept. */
    public final float venters;

    RoomParticles(float roomAir, float venters) {
        this.roomAir = roomAir;
        this.venters = venters;
    }

    public static RoomParticles byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : FULL;
    }

    public static RoomParticles byName(String name) {
        for (RoomParticles mode : VALUES) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return null;
    }

    /**
     * How many of {@code full} particles to send this time at {@code share}: the whole part, plus one more by chance for
     * the fraction, so a share of 0.25 of one puff sends one puff a quarter of the time (fewer bursts) and of eight sends
     * two (smaller bursts).
     */
    public static int scaled(int full, float share, RandomSource random) {
        if (share >= 1f) {
            return full;
        }
        if (share <= 0f || full <= 0) {
            return 0;
        }
        float exact = full * share;
        int whole = (int) exact;
        return whole + (random.nextFloat() < exact - whole ? 1 : 0);
    }
}
