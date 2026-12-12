package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** TownTopia's private enum constructor {@code MemoryTopic(name, ordinal, opener, weight)}. */
@Mixin(value = MemoryTopic.class, remap = false)
public interface MemoryTopicInvoker {

    @Invoker("<init>")
    static MemoryTopic cio$create(String name, int ordinal, ThoughtIcon opener, float weight) {
        throw new AssertionError("mixin");
    }
}
