package com.cio.createinteroperable.thermal.lso;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;

/**
 * Plugs CIO's rooms into Legendary Survival Overhaul's temperature sum.
 *
 * <p>LSO adds up {@code TemperatureModifierRegistry.MODIFIERS.getEntries()}, the entries of its OWN deferred register,
 * not the registry behind it, so a modifier in a CIO register would be registered and never counted. NeoForge lets
 * anyone add to a deferred register until {@code RegisterEvent}, and {@link #register()} runs in CIO's mod constructor,
 * so the modifier goes straight into LSO's. Its id therefore sits in LSO's namespace.</p>
 *
 * <p>Compiled against LSO 2.4.7.2. That field is not a promised API, so a later LSO that moves it only loses this
 * integration, with an error in the log.</p>
 */
public final class LsoIntegration {
    /** Module gate, read by CIOModules. */
    public static final String REQUIRES = Mods.Id.LEGENDARY_SURVIVAL;

    private LsoIntegration() {
    }

    /** Called by CIOModules from the mod constructor, only with LSO installed. */
    public static void register() {
        try {
            TemperatureModifierRegistry.MODIFIERS.register("createinteroperable_room_climate", LsoRoomClimateModifier::new);
        } catch (LinkageError | RuntimeException failed) {
            CreateInteroperable.LOGGER.error(
                    "[Create: Interoperable] Could not add the room climate to Legendary Survival Overhaul's temperature", failed);
        }
    }
}
