package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The one Electro Energetics build CIO is made for when CEE is installed: the Roofino
 * instance's. CEE 1.1 and 1.2 build their solvers differently, so CIO's experimental
 * content says so when it finds any other version. Nothing is switched off.
 */
public final class CeeCanon {
    /** The version string CEE declares in its own {@code neoforge.mods.toml}. */
    public static final String VERSION = "1.21.1-1.2.0-132";

    private static boolean resolved;
    @Nullable
    private static String wrong;

    private CeeCanon() {
    }

    /** The installed CEE version when it is not {@link #VERSION}; null when it is, or CEE is absent. */
    @Nullable
    public static String wrongVersion() {
        if (!resolved && ModList.get() != null) {
            wrong = ModList.get().getModContainerById(Mods.Id.ELECTRO_ENERGETICS)
                    .map(c -> c.getModInfo().getVersion().toString())
                    .filter(version -> !VERSION.equals(version))
                    .orElse(null);
            resolved = true;
        }
        return wrong;
    }

    public static void logIfWrong() {
        String found = wrongVersion();
        if (found != null) {
            CreateInteroperable.LOGGER.warn("Wrong Electro Energetics version: {} is installed, CIO is made for {}. "
                    + "Experimental content may not behave correctly.", found, VERSION);
        }
    }

    /** The red warning line, or null when there is nothing to warn about. */
    @Nullable
    public static Component warning() {
        String found = wrongVersion();
        return found == null ? null
                : Lang.component("tooltip.wrong_cee_version", found, VERSION).withStyle(ChatFormatting.RED);
    }

    /** Adds the warning to a goggle tooltip, under its title. */
    public static void addGoggleWarning(List<Component> tooltip) {
        String found = wrongVersion();
        if (found != null) {
            Lang.translate("tooltip.wrong_cee_version", found, VERSION).style(ChatFormatting.RED).forGoggles(tooltip, 1);
        }
    }
}
