package com.cio.createinteroperable.mixin.dramaticdoors;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/**
 * Applies the Dramatic Doors fixes only with Dramatic Doors installed: two of them patch Create's own
 * {@code Contraption} / {@code AbstractContraptionEntity}, which are always present.
 */
public class DramaticDoorsMixinPlugin extends ModGatedMixinPlugin {
    public DramaticDoorsMixinPlugin() {
        super(Mods.DRAMATIC_DOORS);
    }
}
