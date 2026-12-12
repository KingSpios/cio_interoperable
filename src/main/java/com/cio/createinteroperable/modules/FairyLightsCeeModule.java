package com.cio.createinteroperable.modules;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.fairylights.cee.FairyLightsCee;
import com.cio.createinteroperable.fairylights.cee.FairyLightsCeeWireTypes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Fairy Lights hanging lights on Electro Energetics: string-end nodes and the hidden wiring inside
 * each string ({@link FairyLightsCee}). Inert unless "Enforce Fairy Lights hanging lights power
 * need" is on. Its client-side hiding lives in the {@code fairylightscee} mixin config. Touched only
 * after {@link CIOModules} has checked {@link #REQUIRES}.
 */
public final class FairyLightsCeeModule {
    public static final String REQUIRES = Mods.Id.ELECTRO_ENERGETICS + "," + Mods.Id.FAIRY_LIGHTS;

    private FairyLightsCeeModule() {
    }

    static void register(IEventBus modEventBus) {
        FairyLightsCeeWireTypes.register(modEventBus);
        NeoForge.EVENT_BUS.register(FairyLightsCee.class);
        com.cio.createinteroperable.fairylights.FairyLightsStrings.collectGone = true;
    }
}
