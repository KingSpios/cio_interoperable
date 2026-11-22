package com.cio.createinteroperable.mixin.towntopia;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** TownTopia + Dramatic Doors: the tall-door hooks (see {@link com.cio.createinteroperable.compat.TowntopiaDoors}). */
public class TowntopiaMixinPlugin extends ModGatedMixinPlugin {
    public TowntopiaMixinPlugin() {
        super(Mods.TOWNTOPIA, Mods.DRAMATIC_DOORS);
    }
}
