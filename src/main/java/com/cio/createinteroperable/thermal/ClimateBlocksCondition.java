package com.cio.createinteroperable.thermal;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * Recipe condition {@code createinteroperable:climate_blocks_enabled}: true
 * while {@link TemperatureMods#climateBlocksEnabledForData()} is. Used by the Steam
 * Hearth and Aircon recipes; evaluated when datapacks load, so a config change
 * applies on the next world load (or {@code /reload}).
 */
public final class ClimateBlocksCondition implements ICondition {
    public static final ClimateBlocksCondition INSTANCE = new ClimateBlocksCondition();

    public static final MapCodec<ClimateBlocksCondition> CODEC = MapCodec.unit(INSTANCE).stable();

    private ClimateBlocksCondition() {
    }

    @Override
    public boolean test(IContext context) {
        return TemperatureMods.climateBlocksEnabledForData();
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }

    @Override
    public String toString() {
        return "createinteroperable:climate_blocks_enabled";
    }
}
