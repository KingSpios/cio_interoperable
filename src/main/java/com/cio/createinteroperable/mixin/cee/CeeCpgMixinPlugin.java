package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** The slice of the Electro Energetics integration that touches Power Grid blocks too: needs both. */
public class CeeCpgMixinPlugin extends ModGatedMixinPlugin {
    public CeeCpgMixinPlugin() {
        super(Mods.ELECTRO_ENERGETICS, Mods.POWER_GRID);
    }
}
