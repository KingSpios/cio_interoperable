package com.cio.createinteroperable.thermal.coldsweat;

import com.cio.createinteroperable.compat.Mods;

/**
 * The Cold Sweat module gate (CIOModules reads {@link #REQUIRES} and calls {@link #register()} only with Cold Sweat
 * installed). Kept as a module so the startup line still names it.
 *
 * <p><b>Registers no block heat any more (0.1.280).</b> Up to 0.1.279 this gave the Steam Hearth radiators a Cold
 * Sweat {@code BlockTemp} per heat tier (+15 / 20 / 26 C over 6 / 9 / 12 blocks). That made Cold Sweat behave very
 * differently from Legendary Survival Overhaul, whose radiators deliberately have no block heat:</p>
 * <ul>
 *   <li>it was counted twice: once as block heat on every entity, again as the room's own offset;</li>
 *   <li>it jumped 5-11 C whenever the radiator's effort tier changed (a thermostat or the room filling up);</li>
 *   <li>Cold Sweat's world reading at the radiator, which is the room's "natural" temperature, included it, so the
 *   room, the AC and the thermostat measured against their own heat: a feedback loop.</li>
 * </ul>
 * <p>A radiator's warmth now comes only from the room heat budget plus the small surface term within 3 blocks
 * ({@code ClimateBalance.SURFACE_MAX_C}), exactly as with LSO.</p>
 */
public final class ColdSweatIntegration {
    /** Module gate, read by CIOModules (see its doc). */
    public static final String REQUIRES = Mods.Id.COLD_SWEAT;

    private ColdSweatIntegration() {
    }

    /** Called by CIOModules only with Cold Sweat loaded. Nothing to register: see the class doc. */
    public static void register() {
    }
}
