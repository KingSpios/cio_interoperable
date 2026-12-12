package com.cio.createinteroperable.thermal.climate;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * A block that heats or cools the room it sits in through {@link RoomClimates}: the Steam Hearth, the Urban Decor
 * radiator, the Aircon Venter. It reports its HU/t every server tick with {@link RoomClimates#report}; the room does
 * the rest.
 */
public interface ClimateDevice {
    /** The device's physical blocks, which the room floods out from. Never empty. */
    List<BlockPos> climateSeeds();

    /** The block that decides which room this device is in; one of {@link #climateSeeds()}. */
    BlockPos climateAnchor();

    /**
     * Whether the room's flood spreads out of {@code seed} (one of {@link #climateSeeds()}) in every direction, or
     * only counts it as a cell. A device set into a wall or ceiling (a venter) spreads only from its outlet cell, so
     * its back and sides seal the room like the wall around it; a device standing in the room spreads from all of it.
     */
    default boolean climateSeedSpreads(BlockPos seed) {
        return true;
    }

    /**
     * The height this device reads its room at, if it is a temperature sensor (a thermostat or auxiliary thermometer:
     * one block below itself), else {@link Integer#MIN_VALUE}. What a player in the room feels is the mean of these
     * ({@link ClimateRoom#feltOffsetC()}).
     */
    default int climateSensorY() {
        return Integer.MIN_VALUE;
    }

    /**
     * Extra degrees C felt at {@code pos} from standing right at this device's surface (positive for a heater, negative
     * for a cooler), 0 when idle or far away. Small on purpose: the room's own temperature is what matters.
     */
    default double surfaceOffsetC(BlockPos pos) {
        return 0.0;
    }

    boolean isRemoved();
}
