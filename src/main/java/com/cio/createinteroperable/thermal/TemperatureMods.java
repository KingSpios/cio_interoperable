package com.cio.createinteroperable.thermal;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.compat.Mods;

/**
 * Which temperature mod (if any) CIO's thermal features talk to: Cold Sweat or
 * Legendary Survival Overhaul, one at a time. With both installed, config option
 * {@code temperatureMods.preferLegendarySurvival} picks, and the other is ignored.
 *
 * <p>The climate blocks themselves (Steam Outlet, Steam Hearth, Aircon) need no
 * temperature mod: they register, tick, move steam / air and show their heat
 * tiers on every install. A temperature mod only adds what they do to the
 * world's temperature and to players, behind its own presence check.</p>
 */
public final class TemperatureMods {

    private TemperatureMods() {
    }

    /** A temperature mod is installed and in use. */
    public static boolean present() {
        return Mods.LEGENDARY_SURVIVAL.present() || Mods.COLD_SWEAT.present();
    }

    /** CIO works with Legendary Survival Overhaul. True with both mods installed until the config has loaded. */
    public static boolean usingLegendarySurvival() {
        return Mods.LEGENDARY_SURVIVAL.present() && (!Mods.COLD_SWEAT.present()
                || !CIOConfig.SPEC.isLoaded() || CIOConfig.TEMPERATURE_MODS_PREFER_LEGENDARY_SURVIVAL.get());
    }

    /** CIO works with Cold Sweat. */
    public static boolean usingColdSweat() {
        return Mods.COLD_SWEAT.present() && !usingLegendarySurvival();
    }

    /**
     * Whether Cold Sweat's ambient temperature should reach Power Grid and
     * Electro Energetics devices' own heat model: CIO is using Cold Sweat
     * (Legendary Survival Overhaul never reaches them) AND the {@code temperatureMods.affectGridDevices} config
     * option is on (off by default). False before the config has loaded.
     */
    public static boolean affectGridDevices() {
        return usingColdSweat() && CIOConfig.SPEC.isLoaded() && CIOConfig.TEMPERATURE_MODS_AFFECT_GRID_DEVICES.get();
    }

    /**
     * Whether the Steam Hearth and the Aircon parts are offered (creative tab,
     * recipes via {@link ClimateBlocksCondition}): always with a temperature mod,
     * otherwise per {@code temperatureMods.climateBlocksWithoutTemperatureMod}
     * (on by default). True before the config has loaded.
     */
    public static boolean climateBlocksEnabled() {
        return present() || !CIOConfig.SPEC.isLoaded() || CIOConfig.CLIMATE_BLOCKS_WITHOUT_TEMPERATURE_MOD.get();
    }

    /**
     * {@link #climateBlocksEnabled()} for the recipe condition: datapacks load before the server config does, so the
     * setting is read from its file ({@link CIOConfig#beforeWorld}).
     */
    public static boolean climateBlocksEnabledForData() {
        return present() || CIOConfig.beforeWorld(CIOConfig.CLIMATE_BLOCKS_WITHOUT_TEMPERATURE_MOD);
    }
}
