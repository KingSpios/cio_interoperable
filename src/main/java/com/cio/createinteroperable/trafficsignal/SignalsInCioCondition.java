package com.cio.createinteroperable.trafficsignal;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * Recipe condition {@code createinteroperable:signals_in_cio}: true while CIO registers the CEE-wired signals
 * ({@link SignalGate#cioOwnsSignals()}). With Texel Utopia 0.1.47+ installed its own recipes make them instead.
 */
public final class SignalsInCioCondition implements ICondition {
    public static final SignalsInCioCondition INSTANCE = new SignalsInCioCondition();

    public static final MapCodec<SignalsInCioCondition> CODEC = MapCodec.unit(INSTANCE).stable();

    private SignalsInCioCondition() {
    }

    @Override
    public boolean test(IContext context) {
        return SignalGate.cioOwnsSignals();
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }

    @Override
    public String toString() {
        return "createinteroperable:signals_in_cio";
    }
}
