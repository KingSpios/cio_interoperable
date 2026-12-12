package com.cio.createinteroperable.mixin.towntopiafix;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** TownTopia crash guards: need TownTopia only, always on (no config). */
public class TowntopiaFixMixinPlugin extends ModGatedMixinPlugin {
    public TowntopiaFixMixinPlugin() {
        super(Mods.TOWNTOPIA);
    }
}
