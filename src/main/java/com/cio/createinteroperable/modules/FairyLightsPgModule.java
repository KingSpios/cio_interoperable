package com.cio.createinteroperable.modules;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.fairylights.FairyLightsStrings;
import com.cio.createinteroperable.fairylights.cpg.FairyLightsPg;
import com.cio.createinteroperable.fairylights.cpg.FairyLightsPgCordHandler;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import org.patryk3211.powergrid.electricity.wire.powercord.CordItem;

/**
 * Fairy Lights hanging lights on Power Grid, limited for now to string ends knotted to a CPG Utility
 * Pole ({@link FairyLightsPg}): the cord plug on the knot, and the String Light wiring. Inert unless
 * "Enforce Fairy Lights hanging lights power need" is on. Touched only after {@link CIOModules} has
 * checked {@link #REQUIRES}.
 */
public final class FairyLightsPgModule {
    public static final String REQUIRES = Mods.Id.POWER_GRID + "," + Mods.Id.FAIRY_LIGHTS;

    private FairyLightsPgModule() {
    }

    static void register(IEventBus modEventBus) {
        CordItem.PLACEMENT_HANDLERS.add(new FairyLightsPgCordHandler());
        FairyLightsStrings.powerGridEnd = FairyLightsPg::isPowerGridEnd;
        NeoForge.EVENT_BUS.register(FairyLightsPg.class);
    }
}
