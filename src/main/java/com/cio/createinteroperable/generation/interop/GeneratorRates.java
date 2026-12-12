package com.cio.createinteroperable.generation.interop;

import com.cio.createinteroperable.generation.GeneratorBalance;
import com.george_vi.electroenergetics.config.CEEConfigs;
import org.patryk3211.powergrid.collections.ModdedConfigs;

/**
 * Reads the two mods' own generator settings for the manual's "right now" notes. Needs both mods, so it lives in
 * {@code interop} and {@code BridgeModule} hands it to {@link GeneratorBalance} once the gate has passed. A server config
 * is not loaded until a world is open; the read then fails, which shows as "not available".
 */
public final class GeneratorRates implements GeneratorBalance.RateSource {
    @Override
    public double ceeStressMultiplier() {
        try {
            return CEEConfigs.server().rotorValues.rotorStressMultiplier.getF();
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    @Override
    public double pgTorqueForStress() {
        try {
            return ModdedConfigs.server().kinetics.torqueForStress.getF();
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }
}
