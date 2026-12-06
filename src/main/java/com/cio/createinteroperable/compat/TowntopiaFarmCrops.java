package com.cio.createinteroperable.compat;

import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

import java.util.Map;

/**
 * CIO ships farmer crop definitions in TownTopia's own data format under
 * {@code data/createinteroperable/farmer_crops/<modid>/<crop>.json} (Let's Do addons' farmland crops). TownTopia reads
 * every namespace's {@code farmer_crops} folder and logs an error for a definition naming an unknown item, so this drops
 * ours before it parses them unless the integration is on and the addon in the folder name is installed.
 */
public final class TowntopiaFarmCrops {
    private TowntopiaFarmCrops() {
    }

    public static void filter(Map<ResourceLocation, JsonElement> entries) {
        boolean on = TowntopiaDoors.active();
        entries.keySet().removeIf(id -> {
            if (!"createinteroperable".equals(id.getNamespace())) {
                return false;
            }
            String path = id.getPath();
            int slash = path.indexOf('/');
            return !on || slash < 0 || !ModList.get().isLoaded(path.substring(0, slash));
        });
    }
}
