package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** Applies the ComputerCraft CEE Addon integration only with CC: Tweaked, the addon and Electro Energetics. */
public class CceeMixinPlugin extends ModGatedMixinPlugin {
    public CceeMixinPlugin() {
        super(Mods.CC_TWEAKED, Mods.CC_CEE_ADDON, Mods.ELECTRO_ENERGETICS);
    }
}
