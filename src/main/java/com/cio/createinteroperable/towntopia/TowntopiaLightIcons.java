package com.cio.createinteroperable.towntopia;

import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * The three thought icons and one memory topic CIO adds to TownTopia's own enums (filled in by
 * {@code mixin.towntopialights.ThoughtIconExtendMixin} / {@code MemoryTopicExtendMixin} at enum class init, so they
 * exist even while the config switch is off; they are just never shown then).
 *
 * <p>Network ids are {@code ordinal + 1} (7 bits): TownTopia 0.1.3 has 66 icons, ours become 67, 68 and 69.</p>
 */
public final class TowntopiaLightIcons {

    /** Enum ids (also the texture names under {@code createinteroperable:textures/thought/}). */
    public static final String DARK_ID = "cio_dark";
    public static final String LIGHTS_ID = "cio_lights";
    public static final String THIRSTY_ID = "cio_thirsty";

    /** NEGATIVE: "it's dark in here" (clouds of darkness). */
    @Nullable
    public static ThoughtIcon DARK;
    /** POSITIVE: "the lights work" (lightning bolt); also the opener of {@link #LIGHTS_TOPIC}. */
    @Nullable
    public static ThoughtIcon LIGHTS;
    /** NEGATIVE: "I am thirsty" (water drops, over TownTopia's own thought-bubble background). */
    @Nullable
    public static ThoughtIcon THIRSTY;
    /** Memory: a house lit by working switches; comes up in conversation like any other memory. */
    @Nullable
    public static MemoryTopic LIGHTS_TOPIC;

    private TowntopiaLightIcons() {
    }

    @Nullable
    public static ResourceLocation texture(Object icon) {
        if (icon != null && icon == DARK) {
            return ResourceLocation.fromNamespaceAndPath(CreateInteroperable.ID, "textures/thought/" + DARK_ID + ".png");
        }
        if (icon != null && icon == LIGHTS) {
            return ResourceLocation.fromNamespaceAndPath(CreateInteroperable.ID, "textures/thought/" + LIGHTS_ID + ".png");
        }
        if (icon != null && icon == THIRSTY) {
            return ResourceLocation.fromNamespaceAndPath(CreateInteroperable.ID, "textures/thought/" + THIRSTY_ID + ".png");
        }
        return null;
    }
}
