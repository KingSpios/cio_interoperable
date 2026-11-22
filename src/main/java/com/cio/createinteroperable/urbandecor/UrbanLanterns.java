package com.cio.createinteroperable.urbandecor;

import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * What CIO adds to Urban Decor's stainless steel lanterns: a {@code lit}
 * blockstate (named like Let's Do's, so the shared lamp plumbing in
 * {@code LetsDoLampStates} drives it), added by {@code UrbanLanternBlockMixin}.
 * A lantern is lit only while a Power Kit powers it; CIO's own blockstate file
 * picks Urban Decor's lit model or a dark one.
 */
public final class UrbanLanterns {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");

    private UrbanLanterns() {
    }
}
