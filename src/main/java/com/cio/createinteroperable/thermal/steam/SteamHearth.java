package com.cio.createinteroperable.thermal.steam;

import com.cio.createinteroperable.thermal.climate.ClimateDevice;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import com.cio.createinteroperable.thermal.HeatLevel;

/**
 * Anything that heats its room from piped steam: the assembled Multi Radiator run
 * ({@link RadiatorValveNorthBlockEntity}) and the Urban Decor radiator. Each is a {@link ClimateDevice}: it reports
 * the steam it burns (1 mB = 1 HU) to its room, and the room decides the temperature. {@link CatSteamHearthGoal}
 * only needs the tier and the room's cells.
 */
public interface SteamHearth extends ClimateDevice {
    /**
     * How hard the heater is working (WARM / HOT / BLAZING by its share of its own maximum steam use); COLD when idle
     * or not assembled. Never a statement about the room's temperature.
     */
    HeatLevel getHeatTier();

    /** The heater's room cells right now (server side; empty on the client or before the first report). Never mutated. */
    Set<BlockPos> getRoomCache();

    /** Every physical block of the heater: what the room floods out from and cats lie beside. */
    List<BlockPos> getAllSegmentPositions();

    /** Whether a cat may lie on top of the heater at WARM / HOT; false for a thin wall-mounted panel. */
    default boolean catsMayLieOnTop() {
        return true;
    }

    /**
     * Cells a cat should lie in before falling back to anywhere in the room (the
     * Urban Decor radiator names the 3x3 around it). Empty = no such preference.
     */
    default List<BlockPos> preferredCatSpots() {
        return List.of();
    }

    /** The most HU/t this heater can put out right now, fully fed (its own valve's share of its maximum steam use). */
    double maxHeatHU();

    /** HU/t (= mB/t of steam) it puts out right now. */
    double heatOutputHU();

    /**
     * A {@link ThermostatBlockEntity} in the room limits this heater to {@code throttle} (0..1) of {@link #maxHeatHU()}
     * until game time {@code until}; renewed every second while the thermostat runs, so it lapses on its own.
     */
    void thermostatThrottle(float throttle, long until);

    /** The throttle a thermostat holds on it, or NaN when no thermostat controls it. */
    float thermostatThrottle();

    @Override
    default List<BlockPos> climateSeeds() {
        return getAllSegmentPositions();
    }

    @Override
    default BlockPos climateAnchor() {
        return getBlockPos();
    }

    @Nullable
    Level getLevel();

    BlockPos getBlockPos();
}
