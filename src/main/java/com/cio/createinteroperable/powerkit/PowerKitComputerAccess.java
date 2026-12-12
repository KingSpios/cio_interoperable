package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.grid.Pool;

/**
 * What a computer may read and set on a Tier 2&ndash;4 Power Kit: implemented by
 * both families' substation BlockEntities ({@code PowerKitTier3BlockEntity} for
 * Power Grid, {@code CeePowerKitTier3BlockEntity} for Electro Energetics, which
 * the tier 2 and tier 4 entities extend). The computer integration only ever
 * sees this, so it touches no Power Grid type. Readouts are the kits' own
 * getters, the same numbers the goggles and viewer plates show.
 */
public interface PowerKitComputerAccess {

    /** 2 (Domestic), 3 (Commercial) or 4 (Industrial). */
    int kitTier();

    /** "cpg" or "cee". */
    String kitGrid();

    /** Whether this kit carries the signal nub (CEE node {@link PowerKitSignalNub#NODE_ID}); false without the addon. */
    boolean hasSignalNub();

    boolean isPowered();

    /** The master switch (tiers 2/3) is off, or the tier 4 main lever is at OFF. */
    boolean isSwitchedOff();

    boolean sourceExploded();

    /** Solved intake volts, as the goggles show them. */
    float intakeVoltage();

    int modeIndex();

    int intakeModeCount();

    String intakeModeDisplay(int index);

    double intakeModeVolts(int index);

    /** Server side: drives the intake tap's Create slider, which syncs itself. */
    void setModeIndex(int index);

    float getTotalUsageWatts();

    double totalWatts(Pool pool);

    double poolSoftCapWatts(Pool pool);

    double poolHardCapWatts(Pool pool);

    float getBusVolts(Pool pool);

    boolean sourceRailLive(Pool pool);

    boolean isRailFaulted(Pool pool);

    int linkedApplianceCount(Pool pool);

    float getFaultProgress();

    float getTemperatureC();

    double overheatCelsius();

    /** Watts out of the Line Outlet; 0 on tier 2, which has none. */
    float getLineFeedWatts();

    /** Tiers 3&ndash;4 carry the Line Outlet (pins 2/3); tier 2 does not. */
    boolean hasLineOutlet();

    /** How many voltages the Line Outlet offers: 0 (tier 2), 1 (tier 3, fixed) or more (tier 4). */
    int lineVoltsCount();

    int lineVoltsIndex();

    double lineVoltsAt(int index);

    /** Server side: picks the Line Outlet's voltage. */
    void setLineVoltsIndex(int index);

    /** The levers; only tier 4 shows them (on its control panel), the others stay at full power. */
    PowerKitControls controls();

    /** Persist and sync after a lever change. */
    void controlsChanged();

    /** Intake overvoltage state (every tier). */
    PowerKitGuard guard();

    /** Tier 4's relay / auto tap / shedding / meter / trip log; null on tiers 2&ndash;3. */
    default IndustrialControls industrial() {
        return null;
    }

    /** What {@link #industrial()} reads from the kit; null on tiers 2&ndash;3. */
    default IndustrialControls.Host industrialHost() {
        return null;
    }
}
