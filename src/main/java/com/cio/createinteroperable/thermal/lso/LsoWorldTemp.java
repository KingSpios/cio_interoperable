package com.cio.createinteroperable.thermal.lso;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import sfiomn.legendarysurvivaloverhaul.api.data.manager.TemperatureDataManager;
import sfiomn.legendarysurvivaloverhaul.api.temperature.DynamicModifierBase;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureEnum;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * LSO's temperatures for always-loaded classes: no LSO type in any signature, and callers check
 * {@code TemperatureMods.usingLegendarySurvival()} first, so this only links with LSO installed.
 *
 * <p>LSO's world temperature has two very different parts. The outside (biome, time, altitude, weather) is cheap. Its
 * block heat ({@code BlockModifier}: LSO's Heater and Cooler, campfires, furnaces, torches) is a flood fill up to 20
 * blocks out, and only changes when those blocks do. So CIO reads them apart: {@link #outsideTemperatureC} whenever it
 * likes, {@link #blockInfluenceC} only when a room's heat sources change.</p>
 */
public final class LsoWorldTemp {
    private LsoWorldTemp() {
    }

    /** LSO's world temperature at {@code pos} without any block heat, on the scale its thermometer shows as degrees C. */
    public static double outsideTemperatureC(Level level, BlockPos pos) {
        float sum = 0f;
        for (var holder : TemperatureModifierRegistry.MODIFIERS.getEntries()) {
            if (!holder.equals(TemperatureModifierRegistry.BLOCKS)) {
                ModifierBase modifier = holder.get();
                sum += modifier.getWorldInfluence(null, level, pos);
            }
        }
        float dynamic = 0f;
        for (var holder : TemperatureModifierRegistry.DYNAMIC_MODIFIERS.getEntries()) {
            DynamicModifierBase modifier = holder.get();
            dynamic += modifier.applyDynamicWorldInfluence(null, level, pos, sum, dynamic);
        }
        return sum + dynamic;
    }

    /** What LSO's block heat adds at {@code pos}, degrees C (negative near a Cooler). The expensive part: see the class doc. */
    public static double blockInfluenceC(Level level, BlockPos pos) {
        return TemperatureModifierRegistry.BLOCKS.get().getWorldInfluence(null, level, pos);
    }

    /** Whether {@code temperatureC} is in LSO's frostbite band (LSO's scale rarely drops below 0, so 0 C would almost never trip). */
    public static boolean isFreezingC(double temperatureC) {
        return TemperatureEnum.get((float) temperatureC) == TemperatureEnum.FROSTBITE;
    }

    /** A test for "LSO has block heat data for this block", remembering each block type it sees. Good for one room scan. */
    public static Predicate<BlockState> newSourceProbe() {
        Map<Block, Boolean> known = new IdentityHashMap<>();
        return state -> known.computeIfAbsent(state.getBlock(),
                block -> TemperatureDataManager.getBlock(BuiltInRegistries.BLOCK.getKey(block)) != null);
    }
}
