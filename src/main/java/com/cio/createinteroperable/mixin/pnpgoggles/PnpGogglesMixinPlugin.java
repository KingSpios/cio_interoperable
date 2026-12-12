package com.cio.createinteroperable.mixin.pnpgoggles;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/** Applies the goggle clean-up only when Create: Pipes n Physics is installed. */
public class PnpGogglesMixinPlugin extends ModGatedMixinPlugin {
    public PnpGogglesMixinPlugin() {
        super(Mods.PIPES_N_PHYSICS);
    }
}
