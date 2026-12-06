package com.cio.createinteroperable.mixin.fairylights;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** Applies the Fairy Lights mixins only with Fairy Lights installed; they are name-targeted at its classes. */
public class FairyLightsMixinPlugin extends ModGatedMixinPlugin {
    public FairyLightsMixinPlugin() {
        super(Mods.FAIRY_LIGHTS);
    }
}
