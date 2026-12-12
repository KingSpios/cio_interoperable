package com.cio.createinteroperable.architecture;

import com.cio.createinteroperable.manual.ManualPages;
import com.cio.createinteroperable.manual.ManualPages.Page;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Interoperable Manual's data ({@link ManualPages}) against the resources: every key it builds
 * exists in all eight lang files, every See also points at a real page, page ids are unique, and
 * every item it names has an item model (so a typo can't silently hide a page or an icon).
 */
class ManualPagesTest {
    private static final List<String> LANGS = List.of("en_us", "pt_br", "ru_ru", "fr_fr", "es_mx", "es_es", "de_de", "pl_pl");

    private static Path resources() {
        return Path.of(System.getProperty("cio.resources"));
    }

    @Test
    void everyManualKeyIsInEveryLanguage() throws IOException {
        List<String> missing = new ArrayList<>();
        for (String lang : LANGS) {
            JsonObject json = JsonParser.parseString(Files.readString(
                    resources().resolve("assets/createinteroperable/lang/" + lang + ".json"))).getAsJsonObject();
            for (String key : ManualPages.allKeys()) {
                if (!json.has("createinteroperable." + key)) {
                    missing.add(lang + ": " + key);
                }
            }
        }
        assertTrue(missing.isEmpty(), "Manual keys missing: " + missing);
    }

    @Test
    void pagesAreUniqueAndLinksResolve() {
        Set<String> ids = new HashSet<>();
        List<String> problems = new ArrayList<>();
        for (Page page : ManualPages.PAGES) {
            if (!ids.add(page.id())) {
                problems.add("duplicate page " + page.id());
            }
            if (page.categories().isEmpty()) {
                problems.add(page.id() + " has no category");
            }
        }
        for (Page page : ManualPages.PAGES) {
            for (String related : page.related()) {
                if (ManualPages.page(related) == null) {
                    problems.add(page.id() + " links to unknown page " + related);
                }
            }
            for (var note : page.notes()) {
                if (note.kind() == ManualPages.NoteKind.MODS) {
                    for (String row : note.items()) {
                        String target = ManualPages.rowPage(row);
                        if (target != null && ManualPages.page(target) == null) {
                            problems.add(page.id() + " mod row " + row + " opens an unknown page");
                        }
                    }
                }
            }
        }
        Page climate = ManualPages.page(ManualPages.CONFIG_PAGE + "climate");
        if (climate == null || climate.notes().size() < 5) {
            problems.add("the Settings tab did not get the climate section's options from CIOConfig");
        }
        assertTrue(problems.isEmpty(), String.join("; ", problems));
    }

    @Test
    void namedItemsHaveModels() throws IOException {
        // Hand-made models, plus the ones build.gradle generates (build/generated/sources/*/assets).
        List<Path> roots = new ArrayList<>(List.of(resources()));
        Path generated = resources().getParent().getParent().getParent().resolve("build/generated/sources");
        if (Files.isDirectory(generated)) {
            try (var dirs = Files.list(generated)) {
                dirs.forEach(roots::add);
            }
        }
        List<String> missing = new ArrayList<>();
        for (Page page : ManualPages.PAGES) {
            List<String> items = new ArrayList<>(page.items());
            page.notes().forEach(n -> items.addAll(n.items()));
            for (String id : items) {
                if (!id.startsWith("createinteroperable:")) {
                    continue; // another mod's item: its page hides when that mod is absent
                }
                String path = id.substring(id.indexOf(':') + 1);
                String model = "assets/createinteroperable/models/item/" + path + ".json";
                if (roots.stream().noneMatch(root -> Files.exists(root.resolve(model)))) {
                    missing.add(page.id() + ": " + id);
                }
            }
        }
        assertTrue(missing.isEmpty(), "No item model for: " + missing);
    }
}
