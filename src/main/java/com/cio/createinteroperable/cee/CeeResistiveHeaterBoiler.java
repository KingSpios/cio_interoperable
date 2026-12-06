package com.cio.createinteroperable.cee;

import com.cio.createinteroperable.CIOConfig;
import com.simibubi.create.api.boiler.BoilerHeater;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Lets CEE's Resistive Heater heat a Create Fluid Tank boiler.
 *
 * <p>The heater already turns its electrical power into Create's blaze-burner
 * {@code HEAT_LEVEL} block-state property (so Basins see it), but CEE never
 * registers it in Create's {@link BoilerHeater#REGISTRY}, and a boiler only
 * asks that registry. This registers it with the same mapping Create uses for
 * the Blaze Burner: NONE = no heat, SMOULDERING = passive, FADING/KINDLED = 1,
 * SEETHING = 2. Verified against CEE 1.2.0-132 and Create 6.0.10 jars (2026-11-25).
 *
 * <p>Registered always; config {@code climate.ceeHeaterHeatsBoilers} is read on
 * every call, so turning it off takes effect without a restart.
 */
public final class CeeResistiveHeaterBoiler {

    private static final ResourceLocation HEATER =
            ResourceLocation.fromNamespaceAndPath("electroenergetics", "resistive_heater");

    private CeeResistiveHeaterBoiler() {}

    /** Call from FMLCommonSetupEvent#enqueueWork, with CEE loaded. */
    public static void install() {
        Block heater = BuiltInRegistries.BLOCK.get(HEATER);
        if (heater == Blocks.AIR || BoilerHeater.REGISTRY.get(heater) != null) {
            return; // CEE renamed it, or someone (CEE itself, later) already registered one
        }
        BoilerHeater.REGISTRY.register(heater, (level, pos, state) -> {
            if (!CIOConfig.CLIMATE_CEE_HEATER_HEATS_BOILERS.get()
                    || !state.hasProperty(BlazeBurnerBlock.HEAT_LEVEL)) {
                return BoilerHeater.NO_HEAT;
            }
            HeatLevel heat = state.getValue(BlazeBurnerBlock.HEAT_LEVEL);
            if (heat == HeatLevel.NONE) return BoilerHeater.NO_HEAT;
            if (heat == HeatLevel.SEETHING) return 2;
            if (heat.isAtLeast(HeatLevel.FADING)) return 1;
            return BoilerHeater.PASSIVE_HEAT;
        });
    }
}
