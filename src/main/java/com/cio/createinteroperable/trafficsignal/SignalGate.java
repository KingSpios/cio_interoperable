package com.cio.createinteroperable.trafficsignal;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/**
 * Whether CIO registers the CEE-wired signals itself. They moved to Texel Utopia in its 0.1.47 (CIO 0.1.472) and
 * came back to CIO in 0.1.481 so servers without Texel Utopia keep their placed signals. Exactly one mod owns them:
 * Texel Utopia 0.1.47 or newer when it is installed (it aliases the old {@code createinteroperable:*} ids to its
 * own), CIO otherwise. Kept apart from {@link CIOSignals}, whose static fields name Electro Energetics types, so
 * asking never loads them; FML types only, so the mixin and condition code can ask too.
 */
public final class SignalGate {
    private SignalGate() {
    }

    /** The first Texel Utopia version that registers the signals. */
    private static final ArtifactVersion TEXEL_UTOPIA_SIGNALS = new DefaultArtifactVersion("0.1.47");

    private static Boolean cached;

    /** True when CIO registers the signals: Electro Energetics is loaded and no signal-owning Texel Utopia is. */
    public static boolean cioOwnsSignals() {
        if (cached == null) {
            cached = isLoaded("electroenergetics") && !texelUtopiaOwnsSignals();
        }
        return cached;
    }

    private static boolean texelUtopiaOwnsSignals() {
        ModList mods = ModList.get();
        if (mods != null) {
            return mods.getModContainerById("texelutopia")
                    .map(c -> c.getModInfo().getVersion().compareTo(TEXEL_UTOPIA_SIGNALS) >= 0)
                    .orElse(false);
        }
        LoadingModList loading = LoadingModList.get();
        ModFileInfo file = loading == null ? null : loading.getModFileById("texelutopia");
        return file != null && file.getMods().stream()
                .anyMatch(m -> m.getModId().equals("texelutopia") && m.getVersion().compareTo(TEXEL_UTOPIA_SIGNALS) >= 0);
    }

    private static boolean isLoaded(String id) {
        ModList mods = ModList.get();
        if (mods != null) {
            return mods.isLoaded(id);
        }
        LoadingModList loading = LoadingModList.get();
        return loading != null && loading.getModFileById(id) != null;
    }
}
