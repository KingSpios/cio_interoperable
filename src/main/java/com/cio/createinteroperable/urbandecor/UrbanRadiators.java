package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.thermal.HeatLevel;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The one thing CIO adds to Urban Decor's radiator blockstate: its heat tier,
 * the same enum the Steam Hearth uses. Added by {@code UrbanRadiatorBlockMixin},
 * written by {@link UrbanRadiatorBlockEntity}, and matched by CIO's own
 * {@code urban_decor:radiator} blockstate file to pick the texture.
 */
public final class UrbanRadiators {
    public static final EnumProperty<HeatLevel> HEAT_LEVEL =
            EnumProperty.create("heat_level", HeatLevel.class);

    private UrbanRadiators() {
    }
}
