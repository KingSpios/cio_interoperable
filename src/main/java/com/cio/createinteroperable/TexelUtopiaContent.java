package com.cio.createinteroperable;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * The Texel Utopia content switch (config {@code texelUtopia.contentEnabled}, on by default): the
 * traffic and cosmetic blocks first made for Land of Signals. Off, they leave the creative tab
 * ({@link CIOCreativeTab#TEXEL_UTOPIA}) and their recipes ({@link Condition},
 * {@code createinteroperable:texel_utopia_enabled}); blocks stay registered so placed ones keep working.
 */
public final class TexelUtopiaContent {
    private TexelUtopiaContent() {
    }

    /** True before the config has loaded. */
    public static boolean enabled() {
        return !CIOConfig.SPEC.isLoaded() || CIOConfig.TEXEL_UTOPIA_CONTENT.get();
    }

    /** Recipe condition; evaluated when datapacks load, so a change applies on the next world load. */
    public static final class Condition implements ICondition {
        public static final Condition INSTANCE = new Condition();
        public static final MapCodec<Condition> CODEC = MapCodec.unit(INSTANCE).stable();

        private Condition() {
        }

        @Override
        public boolean test(IContext context) {
            return enabled();
        }

        @Override
        public MapCodec<? extends ICondition> codec() {
            return CODEC;
        }

        @Override
        public String toString() {
            return "createinteroperable:texel_utopia_enabled";
        }
    }
}
