package com.cio.createinteroperable.cpg.spectral;

import net.minecraft.world.item.DyeColor;

/**
 * The two spectral bulbs. Everything else about them is shared: dim light,
 * spawn ward, Factory Light beam (cleansing, faster crops), violet/red fixture
 * look. They differ in colour, particles and what they do to mobs in reach.
 */
public enum SpectralKind {
    /** Ultraviolet: purple; hurts the UV-sensitive mobs, burns them up close; the beam stings. */
    UV("uv", DyeColor.PURPLE, true, new int[] {34, 10, 56}),
    /** Infrared: redstone red; makes every mob in reach glow instead, harms nothing. */
    IR("ir", DyeColor.RED, false, new int[] {52, 6, 5});

    /** Asset prefix: {@code block/<id>_bulb/...}. */
    public final String id;
    /** What PG's fixture renderer tints the glass and glow with while lit. */
    public final DyeColor dye;
    /** Hurts, burns and stings; otherwise highlights. */
    public final boolean harmful;
    /** The dark translucent haze drawn under a Factory Light's rays. */
    public final int[] haze;

    SpectralKind(String id, DyeColor dye, boolean harmful, int[] haze) {
        this.id = id;
        this.dye = dye;
        this.harmful = harmful;
        this.haze = haze;
    }
}
