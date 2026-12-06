package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.compat.Mods;
import java.util.List;
import java.util.Map;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Single-grid names: with only Power Grid or only Electro Energetics installed,
 * the "CPG" / "CEE" in CIO's block and item names tells the player nothing, so
 * "CEE Telephone" reads plain "Telephone".
 *
 * <p>Every name that carries a grid tag has a twin key
 * {@code createinteroperable.single_grid_name.<name key>} in all eight lang
 * files holding the plain name (written per language, since the tag sits in
 * different places: "CEE Telephone", "Telefone CEE", "CEE-Telefon"). After
 * each language file is merged into the client's table, this copies the plain
 * name over the normal one. With both grids (or neither) nothing changes.
 * Client side only: names are translatable components resolved here.</p>
 *
 * <p>Runs once per language in the fallback chain (en_us first, then the
 * selected one), so each language's own plain name wins. Idempotent.</p>
 */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageSingleGridNamesMixin {

    @Unique
    private static final String CIO$PREFIX = "createinteroperable.single_grid_name.";

    @Inject(
            method = "appendFrom(Ljava/lang/String;Ljava/util/List;Ljava/util/Map;Ljava/util/Map;)V",
            at = @At("TAIL"))
    private static void cio$singleGridNames(String languageName, List<Resource> resources,
                                            Map<String, String> destination,
                                            Map<String, Component> componentDestination,
                                            CallbackInfo ci) {
        if (Mods.POWER_GRID.present() == Mods.ELECTRO_ENERGETICS.present()) return;
        for (Map.Entry<String, String> e : List.copyOf(destination.entrySet())) {
            String key = e.getKey();
            if (key.startsWith(CIO$PREFIX)) {
                destination.put(key.substring(CIO$PREFIX.length()), e.getValue());
            }
        }
    }
}
