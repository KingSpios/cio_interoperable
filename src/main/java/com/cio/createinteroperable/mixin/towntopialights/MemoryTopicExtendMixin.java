package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import com.cio.createinteroperable.towntopia.TowntopiaLightIcons;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


/**
 * Appends CIO's LIGHTS memory topic (opener: the lightning-bolt icon, weight 0.6 like TRADED / FAMILY) to
 * TownTopia's {@code MemoryTopic} enum at the end of its class init. {@code VillagerMemory} sizes its arrays from
 * {@code MemoryTopic.count()} per villager and saves them by ordinal, so the new topic gets a slot everywhere;
 * older saves simply lack it (read as never seen). {@code MemoryTopic}'s init triggers {@code ThoughtIcon}'s first,
 * so the bolt icon already exists here.
 */
@Mixin(value = MemoryTopic.class, remap = false)
public abstract class MemoryTopicExtendMixin {

    @Shadow
    @Final
    @Mutable
    private static MemoryTopic[] $VALUES;

    @Shadow
    @Final
    @Mutable
    private static MemoryTopic[] VALUES;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void cio$addLightsTopic(CallbackInfo ci) {
        ThoughtIcon opener = TowntopiaLightIcons.LIGHTS;
        if (opener == null) {
            return;
        }
        int base = $VALUES.length;
        MemoryTopic lights = MemoryTopicInvoker.cio$create("CIO_LIGHTS", base, opener, 0.6F);
        MemoryTopic[] all = new MemoryTopic[base + 1];
        System.arraycopy($VALUES, 0, all, 0, base);
        all[base] = lights;
        $VALUES = all;
        // Same array for both: values() hands out clones of $VALUES. No array .clone() / Arrays.copyOf here: Mixin
        // NPE'd transforming INVOKEVIRTUAL [ThoughtIcon;.clone() (0.1.370) and would hit CHECKCAST [..; the same way.
        VALUES = all;
        TowntopiaLightIcons.LIGHTS_TOPIC = lights;
    }
}
