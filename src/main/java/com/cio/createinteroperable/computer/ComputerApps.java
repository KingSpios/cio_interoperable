package com.cio.createinteroperable.computer;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.AddPackFindersEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * CIO's own CC: Tweaked apps (Folio, Radiotronic, Redsignal, Publister, Telecontrol,
 * KitControl, Microcast, Greenlight, Frostfire), pre-installed on every computer when
 * {@link CIOConfig#COMPUTER_APPS_PREINSTALLED} is on.
 *
 * <p>CC builds each computer's read-only {@code /rom} from the {@code computercraft:lua/rom}
 * folder of every enabled data pack, so the apps ship as a built-in data pack
 * ({@code cio_computer_apps/} in the jar, files in {@code rom/programs} + {@code rom/help/apps.md}).
 * The pack is offered only while the option is on, and always enabled when offered; the option is
 * read each time the server builds its pack list (world load, {@code /reload}). Off: the pack is
 * simply absent, and computers lose the apps on the next world load.</p>
 *
 * <p>Refresh the Lua copies from the app projects with {@code gradlew syncComputerApps}.</p>
 */
public final class ComputerApps {
    private static final String FOLDER = "cio_computer_apps";
    private static final String PACK_ID = "mod/" + CreateInteroperable.ID + ":" + FOLDER;

    private ComputerApps() {
    }

    public static void register(IEventBus modEventBus) {
        if (!ModList.get().isLoaded(Mods.Id.CC_TWEAKED)) return;
        modEventBus.addListener(ComputerApps::onAddPackFinders);
    }

    private static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) return;
        var modInfo = ModList.get().getModContainerById(CreateInteroperable.ID).orElseThrow().getModInfo();
        Path root = modInfo.getOwningFile().getFile().findResource(FOLDER);
        if (!Files.isDirectory(root)) {
            CreateInteroperable.LOGGER.warn("CIO computer apps pack folder {} is missing from the jar", FOLDER);
            return;
        }
        String version = modInfo.getVersion().toString();
        event.addRepositorySource(consumer -> {
            // Datapacks load before the server config does: read the setting from its file (CIOConfig.beforeWorld).
            if (!CIOConfig.beforeWorld(CIOConfig.COMPUTER_APPS_PREINSTALLED)) return;
            Pack pack = Pack.readMetaAndCreate(
                    new PackLocationInfo(PACK_ID, Component.literal("CIO Computer Apps"), PackSource.BUILT_IN,
                            Optional.of(new KnownPack("neoforge", PACK_ID, version))),
                    BuiltInPackSource.fromName(path -> new PathPackResources(path, root)),
                    PackType.SERVER_DATA,
                    new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) consumer.accept(pack);
        });
    }
}
