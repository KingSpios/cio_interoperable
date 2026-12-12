package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.social.ThoughtIcon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** TownTopia's private enum constructor {@code ThoughtIcon(name, ordinal, id, valence)}. */
@Mixin(value = ThoughtIcon.class, remap = false)
public interface ThoughtIconInvoker {

    @Invoker("<init>")
    static ThoughtIcon cio$create(String name, int ordinal, String id, ThoughtIcon.Valence valence) {
        throw new AssertionError("mixin");
    }
}
