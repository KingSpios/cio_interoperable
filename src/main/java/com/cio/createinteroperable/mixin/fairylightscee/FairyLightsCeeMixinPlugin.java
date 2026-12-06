package com.cio.createinteroperable.mixin.fairylightscee;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** Fairy Lights on Electro Energetics: only with both installed. */
public class FairyLightsCeeMixinPlugin extends ModGatedMixinPlugin {
    public FairyLightsCeeMixinPlugin() {
        super(Mods.FAIRY_LIGHTS, Mods.ELECTRO_ENERGETICS);
    }
}
