package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** TownTopia house lights: needs TownTopia only (the switches are matched by id, their mods stay optional). */
public class TowntopiaLightsMixinPlugin extends ModGatedMixinPlugin {
    public TowntopiaLightsMixinPlugin() {
        super(Mods.TOWNTOPIA);
    }
}
