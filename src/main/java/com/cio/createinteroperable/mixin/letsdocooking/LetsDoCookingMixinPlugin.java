package com.cio.createinteroperable.mixin.letsdocooking;

import com.cio.createinteroperable.compat.ModGatedMixinPlugin;
import com.cio.createinteroperable.compat.Mods;

/**
 * Gate for {@code createinteroperable.letsdocooking.mixin.json} (shared cooking heat between
 * Refurbished Furniture and Let's Do): every mixin there touches RF types. The Let's Do targets
 * are name-targeted, so Mixin skips each one whose mod is absent.
 */
public class LetsDoCookingMixinPlugin extends ModGatedMixinPlugin {
    public LetsDoCookingMixinPlugin() {
        super(Mods.REFURBISHED_FURNITURE);
    }
}
