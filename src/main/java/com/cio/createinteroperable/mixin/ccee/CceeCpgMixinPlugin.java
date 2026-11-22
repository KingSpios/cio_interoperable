package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** The Power Grid slice of the ComputerCraft CEE Addon integration: also needs Power Grid. */
public class CceeCpgMixinPlugin extends ModGatedMixinPlugin {
    public CceeCpgMixinPlugin() {
        super(Mods.CC_TWEAKED, Mods.CC_CEE_ADDON, Mods.ELECTRO_ENERGETICS, Mods.POWER_GRID);
    }
}
