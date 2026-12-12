package com.cio.createinteroperable.thermal;

import net.minecraft.util.StringRepresentable;

/** How hard a steam heater is working, shown by its textures and goggle lines. */
public enum HeatLevel implements StringRepresentable {
    FREEZING, COLD, WARM, HOT, BLAZING;

    /** The level's name as a player reads it ({@code thermal.heat_level.*} in the lang file). */
    public net.minecraft.network.chat.MutableComponent label() {
        return com.cio.createinteroperable.Lang.component("thermal.heat_level." + getSerializedName());
    }

    /** The block light a heater casts at this level: a faint glow, not a lamp. */
    public int lightLevel() {
        return switch (this) {
            case WARM -> 2;
            case HOT, BLAZING -> 3;
            default -> 0;
        };
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
