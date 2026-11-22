package com.cio.createinteroperable;

import com.cio.createinteroperable.thermal.ClimateBlocksCondition;
import com.mojang.serialization.MapCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * CIO's own {@code neoforge:conditions} types for its data files, same
 * registration as NeoForge's own (see {@code NeoForgeMod.CONDITION_CODECS}).
 * Registered on every install: a recipe naming an unknown condition type fails
 * to parse instead of being skipped.
 */
public class CIOConditions {
    private static final DeferredRegister<MapCodec<? extends ICondition>> CONDITION_CODECS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, CreateInteroperable.ID);

    /** {@code createinteroperable:climate_blocks_enabled} — the Steam Hearth and Aircon recipes. */
    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<ClimateBlocksCondition>> CLIMATE_BLOCKS_ENABLED =
            CONDITION_CODECS.register("climate_blocks_enabled", () -> ClimateBlocksCondition.CODEC);

    /** {@code createinteroperable:texel_utopia_enabled} — the Texel Utopia (Land of Signals) blocks' recipes. */
    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<TexelUtopiaContent.Condition>> TEXEL_UTOPIA_ENABLED =
            CONDITION_CODECS.register("texel_utopia_enabled", () -> TexelUtopiaContent.Condition.CODEC);

    public static void register(IEventBus modEventBus) {
        CONDITION_CODECS.register(modEventBus);
    }
}
