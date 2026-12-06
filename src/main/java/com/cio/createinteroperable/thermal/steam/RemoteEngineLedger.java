package com.cio.createinteroperable.thermal.steam;

import net.minecraft.core.BlockPos;

/**
 * Added to Create's {@code BoilerData} by {@code BoilerDataMixin}: the share of
 * this boiler each pipe-connected Steam Engine draws (see
 * {@link SteamEngineNetwork}). Engines refresh their share every tick; a share
 * not refreshed for {@link #EXPIRY_TICKS} (the boiler's own tick keeps the
 * clock) is dropped, so a removed engine stops loading the boiler.
 *
 * <p>Shares are recorded on the server only. The client boiler gets the
 * server's totals through the tank's update packet
 * ({@code FluidTankBoilerSyncMixin}) and reports those instead.</p>
 */
public interface RemoteEngineLedger {
    long EXPIRY_TICKS = 20;

    /** Records that the engine at {@code enginePos} draws {@code share} (0..1 of one engine) from this boiler. */
    void createinteroperable$putRemoteShare(BlockPos enginePos, float share, long gameTime);

    /**
     * Records that the Steam Outlet at {@code outletPos} draws {@code share} engines' worth of steam (the steam it
     * made, over {@code ClimateBalance.steamPerEngine()}). Counted like a pipe engine for the boiler's maths, but
     * not in {@link #createinteroperable$pipeEngineCount()}.
     */
    void createinteroperable$putOutletShare(BlockPos outletPos, float share, long gameTime);

    /** How many pipe-connected Steam Engines (not outlets) draw from this boiler, for display. */
    int createinteroperable$pipeEngineCount();
    /** Sum of every live remote engine share, in engines. */
    float createinteroperable$remoteLoad();

    /** How many remote draws (pipe engines and Steam Outlets) are counted in {@code attachedEngines}. */
    int createinteroperable$remoteEngineCount();

    /**
     * The boiler's engine count with each pipe-fed engine counted as its real
     * (fractional) load: {@code attachedEngines} holds them as whole engines.
     */
    float createinteroperable$effectiveEngines();

    /** Client side: the server's {@link #createinteroperable$remoteLoad} / count, from the tank's update packet. */
    void createinteroperable$setSyncedRemote(float load, int count, int pipeEngineCount);
}
