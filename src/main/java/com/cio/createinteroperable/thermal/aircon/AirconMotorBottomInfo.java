package com.cio.createinteroperable.thermal.aircon;

import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * What the fan, the venters, the pressure code, the renderer and the settings screen read from an Aircon Motor,
 * implemented by both the Power Grid and the Electro Energetics block entity. Everything is answered by the shared
 * {@link AirconMotorUnit}, so this interface itself has no dependency on either electrical mod.
 */
public interface AirconMotorBottomInfo {
    /**
     * CEE node id of the middle "Signal/Controls" pin ({@code pin_1_data} in the shared model) that a Peripheral
     * Cable attaches to, on both families: the CEE side registers it as a real node (see
     * {@code CeeAirconMotorBottomBlock}), the PG side gets it through a mixin (see
     * {@code CpgAirconSignalNodeMixin}), same as {@code PowerKitSignalNub} for the Power Kits. Carries nothing
     * electrically - it's the computer link's own cable, not a wire.
     */
    int SIGNAL_NODE = 2;

    /** The shared motor logic and state. */
    AirconMotorUnit unit();

    /** 0 (unpowered) .. 1 (full performance), smoothed — blade speed and pump drive. */
    default float getSmoothedPerformance() {
        return unit().getSmoothedPerformance();
    }

    /** Whether the power switch is on. */
    default boolean isPoweredOn() {
        return unit().isOn();
    }

    /** Whether return air has come back recently — goggle and particle information only. */
    default boolean isReceivingHotAirSupply() {
        return unit().isReceivingReturnAir();
    }

    /** This motor's own face the line's supply air leaves through, if it is the supply end of its line. */
    @Nullable
    default Direction getColdOutSide() {
        return unit().supplySide();
    }

    /** This motor's own face the line's return air comes in through, if it is the return end of its line. */
    @Nullable
    default Direction getHotInSide() {
        return unit().returnSide();
    }

    /** The client-side fan angle, advanced by the renderer. */
    default AirconBladeSpin getBladeSpin() {
        return unit().getBladeSpin();
    }
}
