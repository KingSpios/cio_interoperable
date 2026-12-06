package com.cio.createinteroperable.cooking;

/**
 * Duck interface CIO adds to Refurbished Furniture's frying pan block entity: the cooking
 * progress CIO keeps while a Let's Do heat source (not the RF stove) heats the pan. Saved
 * with the pan under {@link #NBT_KEY}.
 */
public interface PanHeatState {
    String NBT_KEY = "CioCookingHeatProgress";

    int cio$heatProgress();

    void cio$setHeatProgress(int ticks);
}
